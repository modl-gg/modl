package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.DefaultPunishmentTypes;
import gg.modl.backend.settings.data.OffenderThresholdSettings;
import gg.modl.backend.settings.service.OffenderThresholdSettingsService;
import gg.modl.backend.settings.service.PunishmentTypeService;
import gg.modl.backend.support.TestServers;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PlayerStatusCalculatorAutomatedJudgementTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final int CHAT_ABUSE = 6;

    private final Server server = TestServers.server("server", "admin@example.com");
    private final PunishmentTypeService types = mock(PunishmentTypeService.class);
    private final OffenderThresholdSettingsService thresholds = mock(OffenderThresholdSettingsService.class);
    private final PlayerStatusCalculator calculator = new PlayerStatusCalculator(types, thresholds, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void defaults() {
        when(types.getPunishmentTypes(server)).thenReturn(DefaultPunishmentTypes.getAll());
        when(thresholds.getThresholdSettings(server)).thenReturn(OffenderThresholdSettings.defaults());
    }

    @Test
    void anUnconfirmedAutomatedPunishmentCountsNoPoints() {
        int staffPoints = calculator.calculateStatus(server, List.of(punishment(PunishmentIssuerKind.STAFF, List.of()))).socialPoints();

        assertThat(staffPoints).isPositive();
        assertThat(calculator.calculateStatus(server, List.of(punishment(PunishmentIssuerKind.AUTOMATED, List.of()))).socialPoints())
            .isZero();
    }

    @Test
    void aConfirmedAutomatedPunishmentCountsLikeAStaffOne() {
        int staffPoints = calculator.calculateStatus(server, List.of(punishment(PunishmentIssuerKind.STAFF, List.of()))).socialPoints();

        Punishment confirmed = punishment(PunishmentIssuerKind.AUTOMATED, List.of(modification(PunishmentModificationType.AUTOMATED_CONFIRMED)));

        assertThat(calculator.calculateStatus(server, List.of(confirmed)).socialPoints()).isEqualTo(staffPoints);
    }

    @Test
    void anUnconfirmedAutomatedPunishmentStillEnforces() {
        Punishment unconfirmed = punishment(PunishmentIssuerKind.AUTOMATED, List.of());

        assertThat(calculator.isPunishmentActive(unconfirmed)).isTrue();
        assertThat(unconfirmed.awaitsConfirmation()).isTrue();
    }

    @Test
    void aPardonedAutomatedPunishmentNoLongerAwaitsConfirmation() {
        Punishment pardoned = punishment(PunishmentIssuerKind.AUTOMATED, List.of(modification(PunishmentModificationType.MANUAL_PARDON)));

        assertThat(pardoned.awaitsConfirmation()).isFalse();
        assertThat(pardoned.isUnconfirmedJudgement()).isTrue();
    }

    @Test
    void aLinkedBanIsNotAnAutomatedJudgement() {
        Punishment linkedBan = punishment(PunishmentIssuerKind.AUTOMATED, List.of());
        linkedBan.data().setLinkedBanId("parent");

        assertThat(linkedBan.isAutomatedJudgement()).isFalse();
        assertThat(linkedBan.awaitsConfirmation()).isFalse();
    }

    private static Punishment punishment(PunishmentIssuerKind issuerKind, List<PunishmentModification> modifications) {
        Map<String, Object> data = new HashMap<>();
        data.put("duration", 86_400_000L);
        data.put("severity", "regular");
        return new Punishment("p-1", CHAT_ABUSE, "AI Moderator", null, issuerKind, NOW.minusSeconds(60), NOW.minusSeconds(60),
            new ArrayList<>(modifications), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), data);
    }

    private static PunishmentModification modification(PunishmentModificationType type) {
        return new PunishmentModification("m-1", type.name(), NOW.minusSeconds(30), "Staff", null, "", null, null, null);
    }
}
