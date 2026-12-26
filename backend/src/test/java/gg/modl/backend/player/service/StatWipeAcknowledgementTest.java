package gg.modl.backend.player.service;

import static gg.modl.backend.player.service.LifecycleHarness.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.PunishmentOperationResult;
import gg.modl.backend.player.data.punishment.PunishmentOperationStatus;
import gg.modl.backend.player.repository.PunishmentPatch;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StatWipeAcknowledgementTest {
    private static final int MANUAL_BAN = 2;
    private static final long DAY = Duration.ofDays(1).toMillis();

    private final LifecycleHarness harness = new LifecycleHarness();

    @Test
    void aStatWipeOfAPunishmentStillInForceCannotBeMarkedDone() {
        harness.store(punishment("ACTIVE01", NOW.minus(Duration.ofHours(1)), true));

        PunishmentOperationResult result = harness.mutations.completeStatWipe("ACTIVE01");

        assertThat(result.status()).isEqualTo(PunishmentOperationStatus.NO_OP);
        assertThat(result.message()).isEqualTo(PunishmentMutationService.STAT_WIPE_NOT_DUE);
        verify(harness.punishments, never()).patch(anyString(), anyInt(), any());
    }

    @Test
    void aDueStatWipeIsMarkedDone() {
        harness.store(punishment("EXPIRED1", NOW.minus(Duration.ofDays(2)), true));

        PunishmentOperationResult result = harness.mutations.completeStatWipe("EXPIRED1");

        assertThat(result.status()).isEqualTo(PunishmentOperationStatus.SUCCESS);
        verify(harness.punishments).patch("EXPIRED1", 4, PunishmentPatch.builder().statWipeCompletedAt(NOW).build());
    }

    @Test
    void aPunishmentWithoutAStatWipeIsLeftAlone() {
        harness.store(punishment("NOWIPE01", NOW.minus(Duration.ofDays(2)), false));

        assertThat(harness.mutations.completeStatWipe("NOWIPE01").status())
            .isEqualTo(PunishmentOperationStatus.NO_OP);
        verify(harness.punishments, never()).patch(anyString(), anyInt(), any());
    }

    static Punishment punishment(String id, Instant started, boolean wipeAfterExpiry) {
        Map<String, Object> data = new HashMap<>(Map.of(
            "enforcementCategory", "BAN",
            "duration", DAY,
            "wipeAfterExpiry", wipeAfterExpiry));
        return new Punishment(id, MANUAL_BAN, "Mod", null, PunishmentIssuerKind.STAFF, started, started,
            new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), data);
    }
}
