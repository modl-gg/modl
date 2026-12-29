package gg.modl.backend.punishment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentStatus;
import gg.modl.backend.punishment.enforcement.OffenderLevel;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettings;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.punishment.enforcement.PlayerStatusCalculator;
import gg.modl.backend.punishment.service.PunishmentDurationCalculator.DerivedLength;
import gg.modl.backend.punishment.type.DurationDetail;
import gg.modl.backend.punishment.type.OffenseLevelDurations;
import gg.modl.backend.punishment.type.PunishmentDurations;
import gg.modl.backend.punishment.type.PunishmentPoints;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PunishmentEscalationTest {

    private static final int CHEATING_ORDINAL = 14;
    private static final long SECOND_MS = 1000L;
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;
    private static final long MONTH_MS = 30L * DAY_MS;

    private static final long FIRST_DURATION_MS = 7L * SECOND_MS;
    private static final long MEDIUM_DURATION_MS = 14L * SECOND_MS;
    private static final long HABITUAL_PERMANENT_MS = -1L;
    private static final Instant NOW = Instant.parse("2026-06-15T12:00:00Z");
    private static final PunishmentType TYPE = cheatingType();

    private Server server;
    private PunishmentDurationCalculator durationCalculator;

    @BeforeEach
    void setUp() {
        server = mock(Server.class);
        PunishmentTypeService punishmentTypeService = mock(PunishmentTypeService.class);
        OffenderThresholdSettingsService thresholdService = mock(OffenderThresholdSettingsService.class);

        when(punishmentTypeService.getPunishmentTypes(any())).thenReturn(List.of(TYPE));
        when(thresholdService.getThresholdSettings(any())).thenReturn(sixMonthWindowThresholds());

        PlayerStatusCalculator statusCalculator = new PlayerStatusCalculator(punishmentTypeService, thresholdService,
            Clock.fixed(NOW, ZoneOffset.UTC));
        durationCalculator = new PunishmentDurationCalculator(thresholdService, statusCalculator);
    }

    @Test
    void firstOffenseUsesFirstDuration() {
        DerivedLength result = lenientAfter(List.of());

        assertEquals("first", result.offenseLevel().storedName());
        assertEquals(FIRST_DURATION_MS, result.duration().longValue());
        assertEquals("low", result.offenseLevel().statusName());
    }

    @Test
    void expiredPriorOffenseStillEscalatesToMedium() {
        List<Punishment> priorHistory = List.of(expiredLenientBan());

        DerivedLength result = lenientAfter(priorHistory);

        assertEquals("medium", result.offenseLevel().storedName());
        assertEquals(MEDIUM_DURATION_MS, result.duration().longValue());
    }

    @Test
    void enoughExpiredPriorOffensesEscalateToHabitual() {
        List<Punishment> priorHistory = List.of(expiredLenientBan(), expiredLenientBan(), expiredLenientBan());

        DerivedLength result = lenientAfter(priorHistory);

        assertEquals("habitual", result.offenseLevel().storedName());
        assertEquals(HABITUAL_PERMANENT_MS, result.duration().longValue());
    }

    @Test
    void pointsOutsideExpiryWindowDoNotEscalate() {
        Punishment beyondWindow = lenientBan(NOW.minusMillis(7L * MONTH_MS), FIRST_DURATION_MS, null, List.of());

        DerivedLength result = lenientAfter(List.of(beyondWindow));

        assertEquals("first", result.offenseLevel().storedName());
        assertEquals(FIRST_DURATION_MS, result.duration().longValue());
    }

    @Test
    void permanentPriorOffenseAlwaysCounts() {
        Punishment ancientPermanent = lenientBan(NOW.minusMillis(120L * MONTH_MS), HABITUAL_PERMANENT_MS, null, List.of());

        DerivedLength result = lenientAfter(List.of(ancientPermanent));

        assertEquals("medium", result.offenseLevel().storedName());
        assertEquals(MEDIUM_DURATION_MS, result.duration().longValue());
    }

    @Test
    void pardonedPriorOffenseDoesNotCount() {
        PunishmentModification pardon = new PunishmentModification(
            "mod-1", "MANUAL_PARDON", NOW, "Staff", null, "", null, null, null);
        Punishment pardoned = lenientBan(NOW.minusMillis(10L * 60L * SECOND_MS), FIRST_DURATION_MS, null, List.of(pardon));

        DerivedLength result = lenientAfter(List.of(pardoned));

        assertEquals("first", result.offenseLevel().storedName());
        assertEquals(FIRST_DURATION_MS, result.duration().longValue());
    }

    @Test
    void queuedPriorOffenseCounts() {
        DerivedLength result = lenientAfter(List.of(queuedLenientBan()));

        assertEquals("medium", result.offenseLevel().storedName());
        assertEquals(MEDIUM_DURATION_MS, result.duration().longValue());
    }

    @Test
    void offensesQueuedBehindARunningOneEscalateToHabitual() {
        Punishment running = lenientBan(NOW.minusMillis(SECOND_MS), DAY_MS, null, List.of());
        List<Punishment> burst = List.of(running, queuedLenientBan(), queuedLenientBan());

        DerivedLength result = lenientAfter(burst);

        assertEquals("habitual", result.offenseLevel().storedName());
        assertEquals(HABITUAL_PERMANENT_MS, result.duration().longValue());
    }

    @Test
    void pardonedQueuedOffenseDoesNotCount() {
        PunishmentModification pardon = new PunishmentModification(
            "mod-1", "MANUAL_PARDON", NOW, "Staff", null, "", null, null, null);

        DerivedLength result = lenientAfter(List.of(queuedLenientBan(List.of(pardon))));

        assertEquals("first", result.offenseLevel().storedName());
        assertEquals(FIRST_DURATION_MS, result.duration().longValue());
    }

    @Test
    void activePriorOffenseCounts() {
        Punishment stillActive = lenientBan(NOW.minusMillis(SECOND_MS), 60L * 60L * 1000L, null, List.of());

        DerivedLength result = lenientAfter(List.of(stillActive));

        assertEquals("medium", result.offenseLevel().storedName());
        assertEquals(MEDIUM_DURATION_MS, result.duration().longValue());
    }

    @Test
    void aSelectedLevelDecidesTheLength() {
        DerivedLength lowered = durationCalculator.derive(TYPE, "lenient", OffenderLevel.FIRST);
        DerivedLength raised = durationCalculator.derive(TYPE, "lenient", OffenderLevel.HABITUAL);

        assertEquals(FIRST_DURATION_MS, lowered.duration().longValue());
        assertEquals("low", lowered.offenseLevel().statusName());
        assertEquals(HABITUAL_PERMANENT_MS, raised.duration().longValue());
        assertEquals("habitual", raised.offenseLevel().statusName());
    }

    @Test
    void kickPriorOffenseDoesNotCount() {
        Map<String, Object> data = new HashMap<>();
        data.put("duration", 0L);
        Punishment kick = new Punishment(
            "kick-1", 0, "Issuer", null,
            PunishmentIssuerKind.STAFF,
            NOW, NOW.minusMillis(10L * 60L * SECOND_MS), List.of(),
            List.of(), List.of(), List.of(), data);

        DerivedLength result = lenientAfter(List.of(kick));

        assertEquals("first", result.offenseLevel().storedName());
        assertEquals(FIRST_DURATION_MS, result.duration().longValue());
    }

    private static PunishmentType cheatingType() {
        OffenseLevelDurations lenientDurations = new OffenseLevelDurations(
            new DurationDetail(7, "seconds", "ban"),
            new DurationDetail(14, "seconds", "ban"),
            new DurationDetail(14, "days", "permanent ban"));
        return PunishmentType.builder()
            .ordinal(CHEATING_ORDINAL)
            .name("Cheating")
            .category("Gameplay")
            .points(new PunishmentPoints(4, 6, 10))
            .durations(new PunishmentDurations(lenientDurations, lenientDurations, lenientDurations))
            .build();
    }

    private OffenderThresholdSettings sixMonthWindowThresholds() {
        return OffenderThresholdSettings.builder()
            .gameplay(new OffenderThresholdSettings.CategoryThresholds(4, 12, 6))
            .social(new OffenderThresholdSettings.CategoryThresholds(4, 8, 6))
            .build();
    }

    private Punishment expiredLenientBan() {
        return lenientBan(NOW.minusMillis(10L * 60L * SECOND_MS), FIRST_DURATION_MS, null, List.of());
    }

    private Punishment queuedLenientBan() {
        return queuedLenientBan(List.of());
    }

    private Punishment queuedLenientBan(List<PunishmentModification> modifications) {
        Map<String, Object> data = new HashMap<>();
        data.put("duration", FIRST_DURATION_MS);
        data.put("severity", "lenient");
        data.put("status", PunishmentStatus.UNSTARTED);
        return new Punishment(
            "queued-" + System.nanoTime(), CHEATING_ORDINAL, "Issuer", null,
            PunishmentIssuerKind.STAFF,
            NOW, null, new ArrayList<>(modifications),
            List.of(), List.of(), List.of(), data);
    }

    private Punishment lenientBan(Instant started, long durationMs, String status, List<PunishmentModification> modifications) {
        Map<String, Object> data = new HashMap<>();
        data.put("duration", durationMs);
        data.put("severity", "lenient");
        if (status != null) {
            data.put("status", status);
        }
        return new Punishment(
            "punishment-" + started.toEpochMilli() + "-" + durationMs,
            CHEATING_ORDINAL, "Issuer", null,
            PunishmentIssuerKind.STAFF,
            NOW, started, new ArrayList<>(modifications),
            List.of(), List.of(), List.of(), data);
    }

    private DerivedLength lenientAfter(List<Punishment> history) {
        return durationCalculator.derive(TYPE, "lenient", durationCalculator.levelFromHistory(server, TYPE, history));
    }
}
