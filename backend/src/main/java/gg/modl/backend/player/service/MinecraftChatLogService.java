package gg.modl.backend.player.service;

import static gg.modl.backend.database.jooq.Tables.CHAT_LOGS;
import static gg.modl.backend.database.jooq.Tables.COMMAND_LOGS;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.Sequencer;
import gg.modl.backend.database.StorableText;
import gg.modl.backend.database.TextLimits;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.log.repository.ChatLogRepository;
import gg.modl.backend.log.repository.ChatLogRow;
import gg.modl.backend.log.repository.CommandLogRepository;
import gg.modl.backend.log.repository.CommandLogRow;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.redaction.CredentialCommandRedactor;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class MinecraftChatLogService {
    static final int ENTRIES_PER_UNIT = 500;

    private static final int MAX_FETCH_LIMIT = 500;
    private static final String UNKNOWN_USERNAME = "Unknown";

    private final ChatLogRepository chatLogRepository;
    private final CommandLogRepository commandLogRepository;
    private final PlayerRepository playerRepository;
    private final UnitOfWork unitOfWork;
    private final Sequencer sequencer;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public void submitChatLogs(Server server, List<ChatLogCommand> entries) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        submit(
            entries.stream().flatMap(entry -> LogLine.of(
                LogLimits.CHAT, entry.uuid(), entry.username(), entry.message(), entry.timestamp(), entry.server())
                .map(line -> line.withRuleOutcome(entry.blocked(), ChatRuleHits.valid(entry.ruleHits())))).toList(),
            (id, playerId, line) -> new ChatLogRow(id, playerId, line.username(), line.text(), line.server(), line.sentAt(),
                line.blocked(), line.ruleHits()),
            this::storeChatRows);
    }

    private void storeChatRows(List<ChatLogRow> rows, List<LogLine> lines) {
        chatLogRepository.insertAll(rows);
        List<StoredChatLine> stored = new ArrayList<>(rows.size());
        for (int index = 0; index < rows.size(); index++) {
            ChatLogRow row = rows.get(index);
            stored.add(new StoredChatLine(row.id(), row.playerId(), lines.get(index).uuid(), lines.get(index).username(),
                row.serverName(), row.message(), row.sentAt(), row.blocked(), row.ruleHits()));
        }
        ChatLinesStored published = new ChatLinesStored(List.copyOf(stored));
        unitOfWork.afterCommit(() -> events.publishEvent(published));
    }

    public void submitCommandLogs(Server server, List<CommandLogCommand> entries) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        submit(
            entries.stream()
                .flatMap(entry -> LogLine.of(
                    LogLimits.COMMANDS, entry.uuid(), entry.username(), entry.command(), entry.timestamp(), entry.server()))
                .map(LogLine::withoutCredentials)
                .toList(),
            (id, playerId, line) -> new CommandLogRow(id, playerId, line.username(), line.text(), line.server(), line.sentAt()),
            (rows, lines) -> commandLogRepository.insertAll(rows));
    }

    public List<ChatLogEntryView> getChatLogs(Server server, String uuid, int limit) {
        String normalized = UuidUtils.normalize(uuid);
        return recentOfPlayer(normalized, playerId -> chatLogRepository.findRecentByPlayer(playerId, cappedLimit(limit)))
            .stream()
            .map(row -> new ChatLogEntryView(normalized, row.username(), row.message(), row.sentAt().toEpochMilli(), row.serverName(),
                row.blocked(), row.ruleHits()))
            .toList();
    }

    public List<CommandLogEntryView> getCommandLogs(Server server, String uuid, int limit) {
        String normalized = UuidUtils.normalize(uuid);
        return recentOfPlayer(normalized, playerId -> commandLogRepository.findRecentByPlayer(playerId, cappedLimit(limit)))
            .stream()
            .map(row -> new CommandLogEntryView(normalized, row.username(), row.command(), row.sentAt().toEpochMilli(), row.serverName()))
            .toList();
    }

    private <R> List<R> recentOfPlayer(String uuid, Function<String, List<R>> recent) {
        return playerRepository.findByMinecraftUuid(uuid)
            .map(player -> recent.apply(player.getId()))
            .orElse(List.of());
    }

    private <R> void submit(List<LogLine> lines, RowFactory<R> rowFactory, BiConsumer<List<R>, List<LogLine>> insertAll) {
        Instant now = clock.instant();
        for (int start = 0; start < lines.size(); start += ENTRIES_PER_UNIT) {
            List<LogLine> chunk = lines.subList(start, Math.min(start + ENTRIES_PER_UNIT, lines.size()));
            unitOfWork.write(() -> store(chunk, now, rowFactory, insertAll));
        }
    }

    private <R> void store(List<LogLine> lines, Instant now, RowFactory<R> rowFactory, BiConsumer<List<R>, List<LogLine>> insertAll) {
        Map<String, String> usernameByUuid = new TreeMap<>();
        lines.forEach(line -> usernameByUuid.put(line.uuid(), line.username()));
        Map<String, String> playerIds = playerRepository.findOrCreateIdsByMinecraftUuid(usernameByUuid, now);
        insertAll.accept(lines.stream()
            .map(line -> rowFactory.row(sequencer.next(), resolvedPlayerId(playerIds, line.uuid()), line))
            .toList(), lines);
    }

    private static String resolvedPlayerId(Map<String, String> playerIds, String uuid) {
        String playerId = playerIds.get(uuid);
        if (playerId == null) {
            throw new IllegalStateException("findOrCreateIdsByMinecraftUuid returned no id for " + uuid);
        }
        return playerId;
    }

    private static int cappedLimit(int limit) {
        return Math.min(limit, MAX_FETCH_LIMIT);
    }

    @FunctionalInterface
    private interface RowFactory<R> {
        R row(long id, String playerId, LogLine line);
    }

    private record LogLimits(int username, int text, int server) {
        static final LogLimits CHAT = new LogLimits(
            TextLimits.limit(CHAT_LOGS.USERNAME),
            RequestValidationLimits.CHAT_LOG_MESSAGE_MAX_LENGTH,
            TextLimits.limit(CHAT_LOGS.SERVER_NAME));
        static final LogLimits COMMANDS = new LogLimits(
            TextLimits.limit(COMMAND_LOGS.USERNAME),
            RequestValidationLimits.COMMAND_LOG_MAX_LENGTH,
            TextLimits.limit(COMMAND_LOGS.SERVER_NAME));
    }

    private record LogLine(String uuid, String username, String text, Instant sentAt, String server, boolean blocked,
                           List<String> ruleHits) {
        static Stream<LogLine> of(LogLimits limits, @Nullable String uuid, @Nullable String username, @Nullable String text,
                                  long timestamp, @Nullable String server) {
            String canonicalUuid = UuidUtils.dashed(uuid);
            if (canonicalUuid == null) {
                log.debug("Skipped a log line without a valid player UUID");
                return Stream.empty();
            }
            String name = username == null || username.isBlank() ? UNKNOWN_USERNAME : username;
            return Stream.of(new LogLine(
                canonicalUuid,
                storable(name, limits.username()),
                storable(Objects.requireNonNullElse(text, ""), limits.text()),
                Instant.ofEpochMilli(Math.max(timestamp, 0L)),
                storable(Objects.requireNonNullElse(server, ""), limits.server()),
                false,
                List.of()));
        }

        LogLine withoutCredentials() {
            return new LogLine(uuid, username, CredentialCommandRedactor.builtIn().redact(text), sentAt, server, blocked, ruleHits);
        }

        LogLine withRuleOutcome(boolean blockedByRules, List<String> hits) {
            return new LogLine(uuid, username, text, sentAt, server, blockedByRules, hits);
        }

        private static String storable(String value, int maxCodePoints) {
            return CappedText.of(StorableText.strip(value), maxCodePoints);
        }
    }

    public record ChatLogCommand(String uuid, String username, String message, long timestamp, @Nullable String server,
                                 boolean blocked, List<String> ruleHits) {
        public ChatLogCommand {
            ruleHits = ruleHits == null ? List.of() : List.copyOf(ruleHits);
        }

        public ChatLogCommand(String uuid, String username, String message, long timestamp, @Nullable String server) {
            this(uuid, username, message, timestamp, server, false, List.of());
        }
    }

    public record CommandLogCommand(String uuid, String username, String command, long timestamp, @Nullable String server) {
    }

    public record ChatLogEntryView(String uuid, @Nullable String username, String message, long timestamp, String server,
                                   boolean blocked, List<String> ruleHits) {
    }

    public record CommandLogEntryView(String uuid, @Nullable String username, String command, long timestamp, String server) {
    }
}
