package gg.modl.backend.punishment.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

import gg.modl.backend.punishment.repository.PunishmentStore;
import gg.modl.backend.punishment.data.MuteChannels;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModificationType;
import gg.modl.backend.punishment.data.PunishmentNote;
import gg.modl.backend.punishment.dto.response.SimplePunishmentView;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.type.TestPunishmentTypes;

class PunishmentMapperTest {

    private PlayerStatusCalculator statusCalculator;
    private List<PunishmentType> types;

    @BeforeEach
    void setUp() {
        statusCalculator = new PlayerStatusCalculator(
            mock(PunishmentTypeService.class),
            mock(OffenderThresholdSettingsService.class),
            Clock.systemUTC()
        );
        types = List.of(PunishmentType.builder()
            .ordinal(6)
            .name("Chat Abuse")
            .category("Social")
            .build());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void kicksManualMutesAndManualBansShowTheTypedReasonToThePlayer(int typeOrdinal) {
        assertEquals("spam in chat", descriptionShownToThePlayer(typeOrdinal, "spam in chat"));
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 4, 5, 6, 40})
    void everyOtherTypeShowsItsPlayerDescriptionInsteadOfTheInternalReason(int typeOrdinal) {
        assertEquals("Watch your language", descriptionShownToThePlayer(typeOrdinal, "reported by Alex"));
    }

    @Test
    void aTypeWithoutPlayerDescriptionNeverShowsTheInternalReason() {
        Map<String, Object> data = new HashMap<>();
        data.put("reason", "reported by Alex");
        Punishment punishment = punishment(6, List.of(autoNote()), data);

        SimplePunishmentView simple = PunishmentMapper.toSimplePunishment(punishment, TestPunishmentTypes.lookupOf(types), statusCalculator, Map.of(), MuteChannels.NONE);

        assertNull(simple.description());
    }

    @Test
    void staffViewsKeepTheInternalReason() {
        Map<String, Object> data = new HashMap<>();
        data.put("reason", "reported by Alex");
        Punishment punishment = punishment(6, List.of(autoNote()), data);

        assertEquals("reported by Alex", TestPunishmentViews.of(punishment, types).data().get("reason"));
    }

    private String descriptionShownToThePlayer(int typeOrdinal, String reason) {
        Map<String, Object> data = new HashMap<>();
        data.put("reason", reason);
        List<PunishmentType> described = List.of(PunishmentType.builder()
            .ordinal(typeOrdinal)
            .name("Described")
            .category("Social")
            .playerDescription("Watch your language")
            .build());
        Punishment punishment = punishment(typeOrdinal, List.of(autoNote()), data);

        return PunishmentMapper.toSimplePunishment(punishment, TestPunishmentTypes.lookupOf(described), statusCalculator, Map.of(), MuteChannels.NONE).description();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6})
    void aStaffNoteNeverBecomesTheDescriptionThePlayerSees(int typeOrdinal) {
        Map<String, Object> data = new HashMap<>();
        data.put("reason", " ");
        Punishment punishment = punishment(typeOrdinal, List.of(note("informant is Alex"), autoNote()), data);

        SimplePunishmentView simple = PunishmentMapper.toSimplePunishment(punishment, TestPunishmentTypes.lookupOf(types), statusCalculator, Map.of(), MuteChannels.NONE);

        assertNull(simple.description());
    }

    @Test
    void customTypeWithOnlyAutoNoteAndNoReasonHasNoDescription() {
        Map<String, Object> data = new HashMap<>();
        data.put("duration", 3600_000L);
        Punishment punishment = punishment(6, List.of(autoNote()), data);

        SimplePunishmentView simple = PunishmentMapper.toSimplePunishment(punishment, TestPunishmentTypes.lookupOf(types), statusCalculator, Map.of(), MuteChannels.NONE);

        assertNull(simple.description());
    }

    @Test
    void serversReceiveOnlyTheModificationsThatChangeEnforcement() {
        Punishment punishment = punishment(6, List.of(), new HashMap<>());
        for (PunishmentModificationType type : PunishmentModificationType.values()) {
            punishment.getModifications().add(PunishmentStore.change("mod-" + type.name(), type.name(), Instant.now(), 3_600_000L));
        }

        SimplePunishmentView simple = PunishmentMapper.toSimplePunishment(punishment, TestPunishmentTypes.lookupOf(types), statusCalculator, Map.of(), MuteChannels.NONE);

        assertEquals(List.of("MANUAL_PARDON", "APPEAL_ACCEPT", "APPEAL_DURATION_CHANGE", "SYSTEM_PARDON", "MANUAL_DURATION_CHANGE", "ROLLBACK"),
            simple.modifications().stream().map(SimplePunishmentView.Modification::type).toList());
    }

    @Test
    void anUnknownIssuerIsLabelledUnknownInEveryView() {
        Punishment punishment = issuedBy(PunishmentIssuerKind.UNKNOWN, null, null);

        assertEquals("Unknown", TestPunishmentViews.of(punishment, types).issuerName());
        assertEquals("Unknown", PunishmentMapper.toSimplePunishment(punishment, TestPunishmentTypes.lookupOf(types), statusCalculator, Map.of(), MuteChannels.NONE).issuerName());
    }

    @Test
    void theIssuerLabelFollowsTheIssuerKind() {
        Map<String, String> staffNames = Map.of("staff-1", "Resolved Mod");

        assertEquals("Console", PunishmentMapper.issuerLabel(issuedBy(PunishmentIssuerKind.CONSOLE, null, null), staffNames));
        assertEquals("Console", PunishmentMapper.issuerLabel(issuedBy(PunishmentIssuerKind.CONSOLE, "anticheat-bot", null), staffNames));
        assertEquals("Resolved Mod", PunishmentMapper.issuerLabel(issuedBy(PunishmentIssuerKind.STAFF, "Old", "staff-1"), staffNames));
        assertEquals("Old", PunishmentMapper.issuerLabel(issuedBy(PunishmentIssuerKind.STAFF, "Old", "gone"), staffNames));
        assertEquals("Unknown Staff", PunishmentMapper.issuerLabel(issuedBy(PunishmentIssuerKind.STAFF, null, "gone"), staffNames));
        assertEquals("AI Moderator", PunishmentMapper.issuerLabel(issuedBy(PunishmentIssuerKind.AUTOMATED, "AI Moderator", null), staffNames));
    }

    @Test
    void aConsoleEntryKeepsItsGivenNameAndIsConsoleWithoutOne() {
        Map<String, String> staffNames = Map.of("staff-1", "Resolved Mod");

        assertEquals("anticheat-bot", PunishmentMapper.resolveEntryIssuer(null, "anticheat-bot", staffNames));
        assertEquals("Console", PunishmentMapper.resolveEntryIssuer(null, null, staffNames));
        assertEquals("Resolved Mod", PunishmentMapper.resolveEntryIssuer("staff-1", "Old", staffNames));
    }

    private Punishment issuedBy(PunishmentIssuerKind kind, String issuerName, String issuerId) {
        Punishment punishment = punishment(6, List.of(), new HashMap<>());
        punishment.setIssuerKind(kind);
        punishment.setIssuerName(issuerName);
        punishment.setIssuerId(issuerId);
        return punishment;
    }

    private PunishmentNote autoNote() {
        return note("issued 1d mute");
    }

    private PunishmentNote note(String text) {
        return new PunishmentNote("note-" + text.hashCode(), text, Instant.now(), "Mod", null);
    }

    private Punishment punishment(int typeOrdinal, List<PunishmentNote> notes, Map<String, Object> data) {
        return new Punishment(
            "p-1",
            typeOrdinal,
            "Mod",
            null,
            PunishmentIssuerKind.STAFF,
            Instant.now(),
            Instant.now(),
            new ArrayList<>(),
            new ArrayList<>(notes),
            new ArrayList<>(),
            new ArrayList<>(),
            data
        );
    }
}
