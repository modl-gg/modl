package gg.modl.backend.punishment.enforcement;

import static gg.modl.backend.punishment.repository.PunishmentStore.NOW;
import static gg.modl.backend.punishment.repository.PunishmentStore.calculatorAt;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentModification;
import gg.modl.backend.punishment.data.PunishmentStatus;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PlayerStatusCalculatorActiveOrUnstartedTest {
    private static final long HOUR = 3_600_000L;

    private final PlayerStatusCalculator calculator = calculatorAt(NOW);

    @Test
    void punishmentsInForceOrWaitingToStartCount() {
        assertThat(calculator.isPunishmentActiveOrUnstarted(punishment(NOW.minusMillis(HOUR), 2 * HOUR, null, List.of())))
            .isTrue();
        assertThat(calculator.isPunishmentActiveOrUnstarted(punishment(null, 2 * HOUR, PunishmentStatus.UNSTARTED, List.of())))
            .isTrue();
    }

    @Test
    void aQueuedPunishmentIsNotActive() {
        assertThat(calculator.isPunishmentActive(punishment(null, 2 * HOUR, PunishmentStatus.UNSTARTED, List.of()))).isFalse();
    }

    @Test
    void endedOrPardonedPunishmentsDoNotCount() {
        PunishmentModification pardon = new PunishmentModification("m1", "MANUAL_PARDON", NOW, "Staff", null, "Pardoned", null, null, null);

        assertThat(calculator.isPunishmentActiveOrUnstarted(punishment(NOW.minusMillis(3 * HOUR), HOUR, null, List.of())))
            .isFalse();
        assertThat(calculator.isPunishmentActiveOrUnstarted(punishment(null, HOUR, PunishmentStatus.UNSTARTED, List.of(pardon))))
            .isFalse();
    }

    @Test
    void aRollbackEndsEnforcementWithoutBeingAPardon() {
        PunishmentModification rollback = new PunishmentModification("m1", "ROLLBACK", NOW, "Owner", null, "Mistake", null, null, null);
        Punishment inForce = punishment(NOW.minusMillis(HOUR), 2 * HOUR, null, List.of(rollback));

        assertThat(calculator.isPunishmentActiveOrUnstarted(inForce)).isFalse();
        assertThat(calculator.isPunishmentActiveOrUnstarted(punishment(null, HOUR, PunishmentStatus.UNSTARTED, List.of(rollback))))
            .isFalse();
        assertThat(inForce.isPardoned()).isFalse();
        assertThat(inForce.hasRollback()).isTrue();
    }

    private static Punishment punishment(Instant started, long durationMs, String status, List<PunishmentModification> modifications) {
        Map<String, Object> data = new HashMap<>();
        data.put("duration", durationMs);
        if (status != null) {
            data.put("status", status);
        }
        return new Punishment("p1", 2, "Staff", null, PunishmentIssuerKind.STAFF, NOW, started, modifications, List.of(), List.of(), List.of(), data);
    }
}
