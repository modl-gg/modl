package gg.modl.backend.migration.service;

import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTES;
import static gg.modl.backend.database.jooq.Tables.PLAYER_USERNAMES;

import gg.modl.backend.database.TextLimits;
import gg.modl.backend.infrastructure.util.IpAddresses;
import gg.modl.backend.migration.validation.MigrationValidator;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerDataKeys;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.settings.data.PunishmentType;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class MigrationRecordMapper {
    private static final int MAX_NOTE_LENGTH = 5000;

    private final MigrationValidator validator;
    private final ImportedValues values;
    private final ImportedPunishments importedPunishments;

    public MigrationRecordMapper(MigrationValidator validator) {
        this.validator = validator;
        this.values = new ImportedValues(validator);
        this.importedPunishments = new ImportedPunishments(validator, values);
    }

    public Player toPlayer(UUID uuid, Map<?, ?> source, Map<Integer, PunishmentType> typesByOrdinal, Instant importedAt) {
        List<UsernameEntry> usernames = usernames(source.get("usernames"));
        List<AddressSightings> addresses = addresses(source.get("ipList"));
        List<NoteEntry> notes = notes(source.get("notes"));
        List<Punishment> punishments = punishments(source.get("punishments"), typesByOrdinal);
        Stream<Instant> knownDates = Stream.of(
            usernames.stream().map(UsernameEntry::date).filter(Objects::nonNull),
            addresses.stream().flatMap(address -> address.seenAt().stream()),
            notes.stream().map(NoteEntry::getDate),
            punishments.stream().map(Punishment::getIssued)).flatMap(dates -> dates);
        return Player.builder()
            .minecraftUuid(uuid)
            .usernames(usernames)
            .notes(notes)
            .ipAddresses(addresses.stream().map(address -> address.toEntry(importedAt)).toList())
            .punishments(punishments)
            .data(withFirstJoin(knownDates, importedAt))
            .build();
    }

    private static Map<String, Object> withFirstJoin(Stream<Instant> knownDates, Instant importedAt) {
        Map<String, Object> data = new HashMap<>();
        knownDates.filter(date -> date.isBefore(importedAt))
            .min(Comparator.naturalOrder())
            .ifPresent(firstJoin -> data.put(PlayerDataKeys.FIRST_JOIN, firstJoin));
        return data;
    }

    private List<UsernameEntry> usernames(@Nullable Object source) {
        List<UsernameEntry> result = new ArrayList<>();
        for (Map<?, ?> map : ImportedValues.objects(source)) {
            String username = values.label(map.get("username"), TextLimits.limit(PLAYER_USERNAMES.USERNAME));
            Instant date = validator.parseDate(map.get("date"));
            if (username != null && date != null) {
                result.add(new UsernameEntry(username, date));
            }
        }
        result.sort(Comparator.comparing(UsernameEntry::date));
        return result;
    }

    private List<NoteEntry> notes(@Nullable Object source) {
        List<NoteEntry> result = new ArrayList<>();
        for (Map<?, ?> map : ImportedValues.objects(source)) {
            String id = values.label(map.get("id"), Integer.MAX_VALUE);
            String text = values.label(map.get("text"), MAX_NOTE_LENGTH);
            Instant date = validator.parseDate(map.get("date"));
            String issuerName = values.label(map.get("issuerName"), TextLimits.limit(PLAYER_NOTES.ISSUER_NAME));
            if (id != null && text != null && date != null && issuerName != null) {
                result.add(new NoteEntry(noteId(id), text, date, issuerName, null, noteKind(map.get("kind"))));
            }
        }
        return result;
    }

    private static PlayerNoteKind noteKind(@Nullable Object name) {
        return Arrays.stream(PlayerNoteKind.values())
            .filter(kind -> kind.name().equals(name))
            .findFirst()
            .orElse(PlayerNoteKind.NOTE);
    }

    private static String noteId(String sourceId) {
        return TextLimits.canMatch(PLAYER_NOTES.ID, sourceId)
            ? sourceId
            : UUID.nameUUIDFromBytes(sourceId.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private List<AddressSightings> addresses(@Nullable Object source) {
        List<AddressSightings> result = new ArrayList<>();
        for (Map<?, ?> map : ImportedValues.objects(source)) {
            String address = map.get("ipAddress") instanceof String text ? IpAddresses.literalOrNull(text) : null;
            if (address == null) {
                continue;
            }
            List<Instant> logins = ImportedValues.items(map.get("logins")).stream()
                .map(validator::parseDate)
                .filter(Objects::nonNull)
                .toList();
            List<Instant> seenAt = Stream.concat(logins.stream(),
                    Stream.of("firstLogin", "lastLogin").map(field -> validator.parseDate(map.get(field))).filter(Objects::nonNull))
                .sorted()
                .toList();
            result.add(new AddressSightings(address, seenAt, loginCount(map.get("loginCount"), logins.size())));
        }
        return result;
    }

    private static long loginCount(@Nullable Object counted, int listedLogins) {
        long count = counted instanceof Integer || counted instanceof Long ? ((Number) counted).longValue() : 0;
        return count >= 1 ? count : Math.max(listedLogins, 1);
    }

    private List<Punishment> punishments(@Nullable Object source, Map<Integer, PunishmentType> typesByOrdinal) {
        List<Punishment> result = new ArrayList<>();
        for (Map<?, ?> map : ImportedValues.objects(source)) {
            Punishment punishment = importedPunishments.toPunishment(map, typesByOrdinal);
            if (punishment != null) {
                result.add(punishment);
            }
        }
        return result;
    }

    private record AddressSightings(String address, List<Instant> seenAt, long loginCount) {
        private IPEntry toEntry(Instant importedAt) {
            return IPEntry.builder()
                .ipAddress(address)
                .firstLogin(seenAt.isEmpty() ? importedAt : seenAt.getFirst())
                .lastLogin(seenAt.isEmpty() ? importedAt : seenAt.getLast())
                .loginCount(loginCount)
                .build();
        }
    }
}
