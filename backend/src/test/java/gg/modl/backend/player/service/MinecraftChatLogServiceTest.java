package gg.modl.backend.player.service;

import static gg.modl.backend.database.jooq.Tables.CHAT_LOGS;
import static gg.modl.backend.database.jooq.Tables.COMMAND_LOGS;
import static gg.modl.backend.database.jooq.Tables.PLAYERS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.log.repository.ChatLogRepository;
import gg.modl.backend.log.repository.JooqChatLogRepository;
import gg.modl.backend.log.repository.JooqCommandLogRepository;
import gg.modl.backend.player.repository.JooqPlayerRepository;
import gg.modl.backend.player.repository.PlayerRepositories;
import gg.modl.backend.player.service.MinecraftChatLogService.ChatLogCommand;
import gg.modl.backend.player.service.MinecraftChatLogService.ChatLogEntryView;
import gg.modl.backend.player.service.MinecraftChatLogService.CommandLogCommand;
import gg.modl.backend.player.service.MinecraftChatLogService.CommandLogEntryView;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;

class MinecraftChatLogServiceTest {
    private static final String STEVE = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    private static final String ALEX = "11111111-2222-3333-4444-555555555555";

    private final Server server = TestServers.server("server", "admin@example.com");

    @TempDir
    Path directory;

    @SqlContractTest
    void unknownPlayersAreCreatedOnceAndEveryLineIsStoredDespiteARetry(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory, new RetryInjection())) {
            MinecraftChatLogService service = service(database);

            service.submitChatLogs(server, List.of(
                new ChatLogCommand(STEVE.toUpperCase(Locale.ROOT), "Steve", "first", 10, "lobby"),
                new ChatLogCommand(ALEX, "Alex", "hello", 20, "lobby"),
                new ChatLogCommand(STEVE, "Steve", "second", 10, "lobby")));
            service.submitCommandLogs(server, List.of(new CommandLogCommand(STEVE, "Steve", "/help", 30, "lobby")));

            assertThat(database.dsl().select(PLAYERS.MINECRAFT_UUID).from(PLAYERS).fetch(PLAYERS.MINECRAFT_UUID))
                .containsExactlyInAnyOrder(STEVE, ALEX);
            assertThat(database.dsl().fetchCount(CHAT_LOGS)).isEqualTo(3);
            assertThat(database.dsl().fetchCount(COMMAND_LOGS)).isEqualTo(1);
        }
    }

    @SqlContractTest
    void lookupByUuidIsCaseInsensitiveAndNewestFirst(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            MinecraftChatLogService service = service(database);
            service.submitChatLogs(server, List.of(
                new ChatLogCommand(STEVE, "Steve", "older", 10, "lobby"),
                new ChatLogCommand(STEVE, "Steve", "tie first", 42, null),
                new ChatLogCommand(STEVE, "Steve", "tie second", 42, "survival")));

            assertThat(service.getChatLogs(server, STEVE.toUpperCase(Locale.ROOT), 100)).containsExactly(
                new ChatLogEntryView(STEVE, "Steve", "tie second", 42, "survival", false, List.of()),
                new ChatLogEntryView(STEVE, "Steve", "tie first", 42, "", false, List.of()),
                new ChatLogEntryView(STEVE, "Steve", "older", 10, "lobby", false, List.of()));
            assertThat(service.getChatLogs(server, STEVE, 1)).hasSize(1);
            assertThat(service.getChatLogs(server, ALEX, 100)).isEmpty();
        }
    }

    @SqlContractTest
    void commandLinesMapToTheApiView(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            MinecraftChatLogService service = service(database);
            service.submitCommandLogs(server, List.of(new CommandLogCommand(ALEX, "Alex", "/msg hi", 42, "survival")));

            assertThat(service.getCommandLogs(server, ALEX.toUpperCase(Locale.ROOT), 200))
                .containsExactly(new CommandLogEntryView(ALEX, "Alex", "/msg hi", 42, "survival"));
        }
    }

    @SqlContractTest
    void passwordsFromOlderPluginsAreNeverStored(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            MinecraftChatLogService service = service(database);

            service.submitCommandLogs(server, List.of(
                new CommandLogCommand(STEVE, "Steve", "/login hunter2", 1, "lobby"),
                new CommandLogCommand(STEVE, "Steve", "/lo\u0000gin s3cret", 2, "lobby"),
                new CommandLogCommand(STEVE, "Steve", "/msg Alex hi", 3, "lobby")));

            assertThat(database.dsl().select(COMMAND_LOGS.COMMAND).from(COMMAND_LOGS).fetch(COMMAND_LOGS.COMMAND))
                .containsExactlyInAnyOrder("/login [REDACTED]", "/login [REDACTED]", "/msg Alex hi");
        }
    }

    @SqlContractTest
    void aLongCommandIsCappedAtTheCommandLogLimit(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            MinecraftChatLogService service = service(database);
            String command = "/" + "c".repeat(RequestValidationLimits.COMMAND_LOG_MAX_LENGTH + 20);

            service.submitCommandLogs(server, List.of(new CommandLogCommand(ALEX, "Alex", command, 42, "survival")));

            assertThat(service.getCommandLogs(server, ALEX, 10)).containsExactly(new CommandLogEntryView(
                ALEX, "Alex", command.substring(0, RequestValidationLimits.COMMAND_LOG_MAX_LENGTH), 42, "survival"));
        }
    }

    @SqlContractTest
    void unvalidatedSyncLinesAreBoundedInsteadOfFailingTheBatch(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            MinecraftChatLogService service = service(database);
            String wideName = "😀".repeat(64);

            service.submitChatLogs(server, List.of(
                new ChatLogCommand("not-a-uuid", "Ghost", "dropped", 1, "lobby"),
                new ChatLogCommand(null, "Ghost", "dropped", 1, "lobby"),
                new ChatLogCommand(STEVE.replace("-", ""), wideName + "extra", null, 5, "s".repeat(90)),
                new ChatLogCommand(ALEX, " ", "unnamed", 6, "lobby")));

            assertThat(service.getChatLogs(server, STEVE, 10))
                .containsExactly(new ChatLogEntryView(STEVE, wideName, "", 5, "s".repeat(64), false, List.of()));
            assertThat(service.getChatLogs(server, ALEX, 10))
                .containsExactly(new ChatLogEntryView(ALEX, "Unknown", "unnamed", 6, "lobby", false, List.of()));
            assertThat(database.dsl().fetchCount(CHAT_LOGS)).isEqualTo(2);
        }
    }

    @SqlContractTest
    void aLongBatchIsWrittenInBoundedUnits(DialectTarget target) {
        RetryInjection retries = new RetryInjection();
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory, retries)) {
            int lines = MinecraftChatLogService.ENTRIES_PER_UNIT * 2 + 1;

            service(database).submitChatLogs(server, IntStream.range(0, lines)
                .mapToObj(index -> new ChatLogCommand(STEVE, "Steve", "line " + index, index, "lobby"))
                .toList());

            assertThat(retries.injected()).isEqualTo(3);
            assertThat(database.dsl().fetchCount(CHAT_LOGS)).isEqualTo(lines);
        }
    }

    @SqlContractTest
    void aSyncUnitStoresBothBatchesOrNeither(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            MinecraftChatLogService service = service(database);

            assertThatThrownBy(() -> database.unitOfWork().write(() -> {
                service.submitChatLogs(server, List.of(new ChatLogCommand(STEVE, "Steve", "hi", 1, "lobby")));
                service.submitCommandLogs(server, List.of(new CommandLogCommand(STEVE, "Steve", "/help", 2, "lobby")));
                throw new IllegalStateException("the sync failed");
            })).isInstanceOf(IllegalStateException.class);

            assertThat(database.dsl().fetchCount(CHAT_LOGS)).isZero();
            assertThat(database.dsl().fetchCount(COMMAND_LOGS)).isZero();
        }
    }

    @SqlContractTest
    void blockedLinesKeepTheirValidRuleHitsAndAreAnnouncedAfterCommit(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory, new RetryInjection())) {
            List<ChatLinesStored> stored = new ArrayList<>();
            MinecraftChatLogService service = service(database, event -> {
                if (event instanceof ChatLinesStored lines) {
                    stored.add(lines);
                }
            });

            service.submitChatLogs(server, List.of(
                new ChatLogCommand(STEVE, "Steve", "blocked words", 10, "lobby", true, List.of("term:abc", "bogus hit", "regex:r1")),
                new ChatLogCommand(ALEX, "Alex", "fine", 11, "lobby")));

            assertThat(service.getChatLogs(server, STEVE, 10))
                .containsExactly(new ChatLogEntryView(STEVE, "Steve", "blocked words", 10, "lobby", true, List.of("term:abc", "regex:r1")));
            assertThat(stored).singleElement().satisfies(event -> assertThat(event.lines())
                .extracting(StoredChatLine::text, StoredChatLine::blocked, StoredChatLine::ruleHits)
                .containsExactly(tuple("blocked words", true, List.of("term:abc", "regex:r1")), tuple("fine", false, List.of())));
        }
    }

    @SqlContractTest
    void chatLinesSentAgainAreStoredAndAnnouncedOnce(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory, new RetryInjection())) {
            List<ChatLinesStored> announced = new ArrayList<>();
            MinecraftChatLogService service = service(database, event -> {
                if (event instanceof ChatLinesStored lines) {
                    announced.add(lines);
                }
            });
            ChatLogCommand first = new ChatLogCommand(STEVE, "Steve", "first", 10, "lobby");
            ChatLogCommand second = new ChatLogCommand(ALEX, "Alex", "second", 20, null);
            ChatLogCommand sameTextLater = new ChatLogCommand(STEVE, "Steve", "first", 15, "lobby");

            service.submitChatLogs(server, List.of(first, second));
            service.submitChatLogs(server, List.of(first, second));
            service.submitChatLogs(server, List.of(first, sameTextLater, second));

            assertThat(service.getChatLogs(server, STEVE, 10)).extracting(ChatLogEntryView::message, ChatLogEntryView::timestamp)
                .containsExactly(tuple("first", 15L), tuple("first", 10L));
            assertThat(service.getChatLogs(server, ALEX, 10)).extracting(ChatLogEntryView::message).containsExactly("second");
            assertThat(announced).extracting(event -> event.lines().stream().map(line -> line.sentAt().toEpochMilli()).toList())
                .containsExactly(List.of(10L, 20L), List.of(15L));
        }
    }

    @SqlContractTest
    void commandLinesSentAgainAreStoredOnceAlsoWhenRedacted(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            MinecraftChatLogService service = service(database);
            CommandLogCommand login = new CommandLogCommand(STEVE, "Steve", "/login hunter2", 1, "lobby");
            CommandLogCommand help = new CommandLogCommand(STEVE, "Steve", "/help", 2, "lobby");

            service.submitCommandLogs(server, List.of(login));
            service.submitCommandLogs(server, List.of(login, help));

            assertThat(service.getCommandLogs(server, STEVE, 10)).extracting(CommandLogEntryView::command)
                .containsExactly("/help", "/login [REDACTED]");
        }
    }

    @SqlContractTest
    void theSameTextTwiceInOneBatchIsKeptTwice(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            MinecraftChatLogService service = service(database);
            ChatLogCommand line = new ChatLogCommand(STEVE, "Steve", "hi", 1, "lobby");

            service.submitChatLogs(server, List.of(line, line));

            assertThat(service.getChatLogs(server, STEVE, 10)).hasSize(2);
        }
    }

    @SqlContractTest
    void aLineFarFromTheOthersDoesNotReadTheHistoryBetweenThem(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            JooqChatLogRepository chatLogs = spy(new JooqChatLogRepository(database.dsl(), database.unitOfWork()));
            MinecraftChatLogService service = service(database, chatLogs, event -> { });
            Instant dated = Instant.EPOCH.plus(Duration.ofDays(1));
            Instant soonAfter = dated.plusSeconds(1);
            List<ChatLogCommand> lines = List.of(
                new ChatLogCommand(STEVE, "Steve", "dated", dated.toEpochMilli(), "lobby"),
                new ChatLogCommand(STEVE, "Steve", "undated", 0, "lobby"),
                new ChatLogCommand(STEVE, "Steve", "soon after", soonAfter.toEpochMilli(), "lobby"));

            service.submitChatLogs(server, lines);
            service.submitChatLogs(server, lines);

            verify(chatLogs, times(2)).findStoredBetween(any(), eq(Instant.EPOCH), eq(Instant.EPOCH));
            verify(chatLogs, times(2)).findStoredBetween(any(), eq(dated), eq(soonAfter));
            verify(chatLogs, times(4)).findStoredBetween(any(), any(), any());
            assertThat(service.getChatLogs(server, STEVE, 10)).extracting(ChatLogEntryView::message)
                .containsExactly("soon after", "dated", "undated");
        }
    }

    @SqlContractTest
    void nothingIsAnnouncedWhenTheUnitRollsBack(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, directory)) {
            List<Object> events = new ArrayList<>();
            MinecraftChatLogService service = service(database, events::add);

            assertThatThrownBy(() -> database.unitOfWork().write(() -> {
                service.submitChatLogs(server, List.of(new ChatLogCommand(STEVE, "Steve", "hi", 1, "lobby")));
                throw new IllegalStateException("the sync failed");
            })).isInstanceOf(IllegalStateException.class);

            assertThat(events).isEmpty();
        }
    }

    private static MinecraftChatLogService service(SqlTestDatabase database) {
        return service(database, event -> { });
    }

    private static MinecraftChatLogService service(SqlTestDatabase database, ApplicationEventPublisher events) {
        return service(database, new JooqChatLogRepository(database.dsl(), database.unitOfWork()), events);
    }

    private static MinecraftChatLogService service(SqlTestDatabase database, ChatLogRepository chatLogs, ApplicationEventPublisher events) {
        JooqPlayerRepository players = new JooqPlayerRepository(database.dsl(), database.unitOfWork(), database.insertIfAbsent(),
            database.upserts(), database.childRows(), database.jsonColumns(), PlayerRepositories.NOTIFICATION_EXPIRY,
            database.clock());
        return new MinecraftChatLogService(
            chatLogs,
            new JooqCommandLogRepository(database.dsl(), database.unitOfWork()),
            players, database.unitOfWork(), database.sequencer(), database.clock(), events);
    }
}
