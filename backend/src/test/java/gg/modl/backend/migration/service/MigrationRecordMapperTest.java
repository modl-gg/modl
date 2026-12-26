package gg.modl.backend.migration.service;

import static gg.modl.backend.database.jooq.Tables.PLAYER_NOTES;
import static gg.modl.backend.database.jooq.Tables.PLAYER_USERNAMES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import gg.modl.backend.database.TextLimits;
import gg.modl.backend.migration.validation.MigrationValidator;
import gg.modl.backend.player.data.IPEntry;
import gg.modl.backend.player.data.NoteEntry;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNoteKind;
import gg.modl.backend.player.data.UsernameEntry;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentState;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.proto.fixtures.PluginImportFile;
import java.math.BigInteger;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class MigrationRecordMapperTest {
    private static final Instant IMPORTED_AT = Instant.parse("2026-01-15T10:00:00Z");
    private static final String ISSUED = "2025-03-01T10:00:00Z";
    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final Map<Integer, PunishmentType> TYPES = Map.of(
        0, PunishmentType.builder().ordinal(0).name("Kick").build(),
        1, PunishmentType.builder().ordinal(1).name("Manual Mute").build(),
        2, PunishmentType.builder().ordinal(2).name("Manual Ban").build(),
        20, PunishmentType.builder().ordinal(20).name("Bad Name").permanentUntilUsernameChange(true).build());

    private final MigrationRecordMapper mapper = new MigrationRecordMapper(new MigrationValidator());

    @Test
    void thePlayerThePluginExportsIsReadWhole() {
        Player player = exported(0);

        assertThat(player.getMinecraftUuid()).isEqualTo(UUID.fromString("dfc1d5fe-106e-47b2-93b0-f2a9b0dc1f86"));
        assertThat(player.getUsernames()).containsExactly(
            new UsernameEntry("FormerName", Instant.parse("2024-02-01T09:00:00Z")),
            new UsernameEntry("FormerName", Instant.parse("2024-05-20T18:30:00Z")),
            new UsernameEntry("CurrentName", Instant.parse("2025-06-10T12:00:00Z")));
        assertThat(player.getIpAddresses())
            .extracting(IPEntry::getIpAddress, IPEntry::getFirstLogin, IPEntry::getLastLogin, IPEntry::getLoginCount)
            .containsExactly(
                tuple("203.0.113.7", Instant.parse("2024-02-01T09:00:00Z"), Instant.parse("2024-05-20T18:30:00Z"), 2L),
                tuple("198.51.100.20", Instant.parse("2025-06-10T12:00:00Z"), Instant.parse("2025-06-10T12:00:00Z"), 1L));
        assertThat(player.getNotes())
            .extracting(NoteEntry::getId, NoteEntry::getKind, NoteEntry::getText, NoteEntry::getIssuerName, NoteEntry::getDate)
            .containsExactly(
                tuple("litebans-warning-4", PlayerNoteKind.WARNING, "Stop spamming", "Moderator", Instant.parse("2024-03-01T10:00:00Z")),
                tuple("litebans-note-5", PlayerNoteKind.NOTE, "Asked about the shop rules", "Moderator",
                    Instant.parse("2024-03-02T10:00:00Z")));
        assertThat(player.data().firstJoin()).isEqualTo(Instant.parse("2024-02-01T09:00:00Z"));
    }

    @Test
    void thePunishmentsThePluginExportsAreReadWhole() {
        List<Punishment> punishments = exported(0).getPunishments();

        assertThat(punishments).extracting(Punishment::getId, Punishment::getTypeOrdinal, Punishment::getIssuerName,
                Punishment::getIssuerKind, Punishment::enforcementCategory)
            .containsExactly(
                tuple("litebans-ban-1", 2, "Console", PunishmentIssuerKind.CONSOLE, ResolvedCategory.BAN),
                tuple("litebans-mute-2", 1, "Moderator", PunishmentIssuerKind.STAFF, ResolvedCategory.MUTE),
                tuple("litebans-kick-3", 0, "Unknown", PunishmentIssuerKind.UNKNOWN, ResolvedCategory.NONE));
        Punishment ban = punishments.getFirst();
        assertThat(ban.getIssued()).isEqualTo(Instant.parse("2025-07-01T20:15:00Z"));
        assertThat(ban.getStarted()).isEqualTo(Instant.parse("2025-07-01T20:15:00Z"));
        assertThat(ban.getModifications()).isEmpty();
        assertThat(ban.data().altBlocking()).isTrue();
        assertThat(ban.data().asMap()).containsAllEntriesOf(Map.of("reason", "Cheating", "duration", 0L,
            "importedFrom", "litebans", "importDate", "2026-01-15T10:00:00Z"));
        assertThat(PunishmentState.activeUntil(ban)).isEqualTo(PunishmentState.MAX);

        Punishment mute = punishments.get(1);
        assertThat(mute.data().duration()).isEqualTo(604_800_000L);
        assertThat(mute.data().altBlocking()).isFalse();
        assertThat(mute.data().status()).isEqualTo("Pardoned");
        assertThat(mute.getModifications())
            .extracting(PunishmentModification::type, PunishmentModification::date, PunishmentModification::issuerName,
                PunishmentModification::reason)
            .containsExactly(tuple("MANUAL_PARDON", Instant.parse("2024-04-03T08:00:00Z"), "Admin", "Appeal accepted"));
        assertThat(PunishmentState.activeUntil(mute)).isEqualTo(PunishmentState.INACTIVE);

        assertThat(punishments.get(2).data().reason()).isNull();
        assertThat(punishments).allSatisfy(punishment -> assertThat(punishment.getNotes()).isEmpty());
    }

    @Test
    void aPlayerWithoutHistoryKeepsTheOneNameItHas() {
        Player player = exported(1);

        assertThat(player.getUsernames()).extracting(UsernameEntry::username).containsExactly("SecondPlayer");
        assertThat(player.getIpAddresses()).isEmpty();
        assertThat(player.getNotes()).isEmpty();
        assertThat(player.getPunishments()).isEmpty();
        assertThat(player.data().firstJoin()).isEqualTo(Instant.parse("2025-01-05T16:20:00Z"));
    }

    @Test
    void theFirstJoinIsTheEarliestDateTheFileKnows() {
        assertThat(firstJoin(Map.of("ipList", List.of(Map.of("ipAddress", "203.0.113.7", "firstLogin", "2024-01-01T00:00:00Z")),
            "usernames", List.of(Map.of("username", "Name", "date", ISSUED))))).isEqualTo(Instant.parse("2024-01-01T00:00:00Z"));
        assertThat(firstJoin(Map.of("notes", List.of(note("NOTE", "watch this player"))))).isEqualTo(Instant.parse(ISSUED));
        assertThat(firstJoin(Map.of("punishments", List.of(ban(Map.of()))))).isEqualTo(Instant.parse(ISSUED));
    }

    @Test
    void aFileWithoutAnEarlierDateSetsNoFirstJoin() {
        assertThat(firstJoin(Map.of())).isNull();
        assertThat(firstJoin(Map.of("ipList", List.of(Map.of("ipAddress", "203.0.113.7", "logins", List.of()))))).isNull();
        assertThat(firstJoin(Map.of("usernames", List.of(Map.of("username", "Name", "date", IMPORTED_AT.toString()))))).isNull();
    }

    @Test
    void anAddressWithoutADateIsSeenOnceAtTheImport() {
        assertThat(address(Map.of("ipAddress", "203.0.113.7", "logins", List.of())))
            .extracting(IPEntry::getFirstLogin, IPEntry::getLastLogin, IPEntry::getLoginCount)
            .containsExactly(IMPORTED_AT, IMPORTED_AT, 1L);
    }

    @Test
    void theCountedLoginsWinOverTheListedOnes() {
        IPEntry address = address(Map.of("ipAddress", "203.0.113.7", "firstLogin", "2025-01-01T00:00:00Z",
            "lastLogin", "2025-03-01T00:00:00Z", "loginCount", 40, "logins", List.of("2025-01-01T00:00:00Z", "2025-03-01T00:00:00Z")));

        assertThat(address.getLoginCount()).isEqualTo(40L);
        assertThat(address.getFirstLogin()).isEqualTo(Instant.parse("2025-01-01T00:00:00Z"));
        assertThat(address.getLastLogin()).isEqualTo(Instant.parse("2025-03-01T00:00:00Z"));
    }

    @Test
    void anUnusableLoginCountFallsBackToTheListedLogins() {
        List<String> logins = List.of("2025-03-01T00:00:00Z", "2025-01-01T00:00:00Z", "2025-02-15T00:00:00Z");

        for (Object unusable : List.of(0, -4, 1.5, "7")) {
            IPEntry address = address(Map.of("ipAddress", "203.0.113.7", "loginCount", unusable, "logins", logins));
            assertThat(address.getLoginCount()).isEqualTo(3L);
            assertThat(address.getFirstLogin()).isEqualTo(Instant.parse("2025-01-01T00:00:00Z"));
            assertThat(address.getLastLogin()).isEqualTo(Instant.parse("2025-03-01T00:00:00Z"));
        }
    }

    @Test
    void anEntryThatIsNoAddressLiteralIsLeftOut() {
        assertThat(map(Map.of("ipList", List.of(Map.of("ipAddress", "play.example.com", "firstLogin", ISSUED)))).getIpAddresses())
            .isEmpty();
    }

    @Test
    void usernamesAreOrderedByDateAndFittedToTheColumn() {
        int limit = TextLimits.limit(PLAYER_USERNAMES.USERNAME);
        Player player = map(Map.of("usernames", List.of(
            Map.of("username", "n".repeat(limit + 10), "date", "2025-02-01T00:00:00Z"),
            Map.of("username", "Older", "date", "2025-01-01T00:00:00Z"))));

        assertThat(player.getUsernames()).extracting(UsernameEntry::username).containsExactly("Older", "n".repeat(limit));
    }

    @Test
    void aNoteOfAnUnknownKindStaysAPlainNoteWithItsWholeText() {
        Player player = map(Map.of("notes", List.of(note("REMINDER", "WARNING: kept as typed"), note("WARNING", "stop spamming"))));

        assertThat(player.getNotes()).extracting(NoteEntry::getKind, NoteEntry::getText).containsExactly(
            tuple(PlayerNoteKind.NOTE, "WARNING: kept as typed"),
            tuple(PlayerNoteKind.WARNING, "stop spamming"));
    }

    @Test
    void aNoteIdLongerThanItsColumnIsReplacedByAStableOne() {
        String overlong = "n".repeat(TextLimits.limit(PLAYER_NOTES.ID) + 1);
        Map<String, Object> source = Map.of("notes", List.of(merged(note("NOTE", "watch this player"), Map.of("id", overlong))));

        String id = map(source).getNotes().getFirst().getId();

        assertThat(id).hasSizeLessThanOrEqualTo(TextLimits.limit(PLAYER_NOTES.ID)).isEqualTo(map(source).getNotes().getFirst().getId());
    }

    @Test
    void aBanInactiveAtTheSourceWithoutARemovalIsImportedPardoned() {
        Punishment imported = punishment(Map.of("data", Map.of("active", false)));

        assertThat(imported.getModifications()).extracting(PunishmentModification::type, PunishmentModification::date)
            .containsExactly(tuple("SYSTEM_PARDON", Instant.parse(ISSUED)));
        assertThat(imported.isPardoned()).isTrue();
        assertThat(PunishmentState.activeUntil(imported)).isEqualTo(PunishmentState.INACTIVE);
    }

    @Test
    void anEnormousDurationSaturatesInsteadOfWrapping() {
        Punishment imported = punishment(Map.of("started", ISSUED, "duration", BigInteger.TWO.pow(70)));

        assertThat(imported.data().duration()).isEqualTo(Long.MAX_VALUE);
        assertThat(PunishmentState.activeUntil(imported)).isEqualTo(PunishmentState.MAX);
    }

    @Test
    void anOverlongReasonIsCut() {
        assertThat(punishment(Map.of("reason", "r".repeat(1500))).data().reason()).isEqualTo("r".repeat(1000));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 6, 20, 999})
    void aPunishmentOutsideTheBuiltInTypesIsLeftOut(int typeOrdinal) {
        assertThat(map(Map.of("punishments", List.of(ban(Map.of("typeOrdinal", typeOrdinal))))).getPunishments()).isEmpty();
    }

    @Test
    void onlyTheFieldsThePluginWritesAreRead() {
        Player player = map(Map.of(
            "data", Map.of("isOnline", true, "linkedAccounts", List.of(UUID.randomUUID().toString()), "totalPlaytimeSeconds", 50),
            "ipAddresses", List.of(Map.of("ipAddress", "203.0.113.7", "firstLogin", ISSUED)),
            "punishments", List.of(ban(Map.of(
                "issuerId", "staff-1",
                "attachedTicketIds", List.of("BUG-1"),
                "evidence", List.of("a screenshot"),
                "notes", List.of(Map.of("text", "Spamming the chat", "date", ISSUED)),
                "data", Map.of("blockedName", "BadName", "statWipeCompleted", true, "wipeAfterExpiry", true))))));

        assertThat(player.data().isOnline()).isFalse();
        assertThat(player.data().linkedAccountUuids()).isEmpty();
        assertThat(player.data().totalPlaytimeSeconds()).isNull();
        assertThat(player.getIpAddresses()).isEmpty();
        Punishment punishment = player.getPunishments().getFirst();
        assertThat(punishment.getIssuerId()).isNull();
        assertThat(punishment.getAttachedTicketIds()).isEmpty();
        assertThat(punishment.getEvidence()).isEmpty();
        assertThat(punishment.data().reason()).isNull();
        assertThat(punishment.data().asMap()).containsOnlyKeys("enforcementCategory");
    }

    private Player exported(int index) {
        Map<?, ?> file = JsonMapper.shared().readValue(PluginImportFile.json(), Map.class);
        Map<?, ?> player = (Map<?, ?>) ((List<?>) file.get("players")).get(index);
        return mapper.toPlayer(UUID.fromString((String) player.get("minecraftUuid")), player, TYPES, IMPORTED_AT);
    }

    private Instant firstJoin(Map<String, Object> source) {
        return map(source).data().firstJoin();
    }

    private IPEntry address(Map<String, Object> source) {
        return map(Map.of("ipList", List.of(source))).getIpAddresses().getFirst();
    }

    private Punishment punishment(Map<String, Object> fields) {
        return map(Map.of("punishments", List.of(ban(fields)))).getPunishments().getFirst();
    }

    private static Map<String, Object> ban(Map<String, Object> fields) {
        return merged(Map.of("_id", "litebans-ban-1", "typeOrdinal", 2, "issued", ISSUED), fields);
    }

    private static Map<String, Object> note(String kind, String text) {
        return Map.of("id", "litebans-note-1", "kind", kind, "text", text, "date", ISSUED, "issuerName", "Mod");
    }

    private static Map<String, Object> merged(Map<String, Object> first, Map<String, Object> second) {
        Map<String, Object> result = new HashMap<>(first);
        result.putAll(second);
        return result;
    }

    private Player map(Map<String, Object> source) {
        return mapper.toPlayer(PLAYER, source, TYPES, IMPORTED_AT);
    }
}
