package gg.modl.backend.player.service;

import static gg.modl.backend.player.service.LifecycleHarness.NOW;
import static gg.modl.backend.player.service.StatWipeAcknowledgementTest.punishment;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.StatWipeDeliveries;
import gg.modl.backend.network.StatWipeDeliveriesFixture;
import gg.modl.backend.player.data.punishment.PunishmentOperationResult;
import gg.modl.backend.player.data.punishment.PunishmentOperationStatus;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.TestServers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StatWipeAcknowledgementsTest {
    private static final String WIPE = "WIPE0001";

    private final LifecycleHarness harness = new LifecycleHarness();
    private final StatWipeDeliveries deliveries = mock(StatWipeDeliveries.class);
    private final StatWipeAcknowledgements acknowledgements = new StatWipeAcknowledgements(deliveries, harness.mutations);
    private final Server server = TestServers.server("Server", "owner@example.com");

    @Test
    void aRefusedAcknowledgementLeavesItsServerOutstanding() {
        deliveredTo("lobby", "survival");
        harness.store(punishment(WIPE, NOW.minus(Duration.ofHours(1)), true));

        assertThat(acknowledge("lobby").message()).isEqualTo(PunishmentMutationService.STAT_WIPE_NOT_DUE);

        harness.store(punishment(WIPE, NOW.minus(Duration.ofDays(2)), true));
        PunishmentOperationResult survival = acknowledge("survival");

        assertThat(survival.status()).isEqualTo(PunishmentOperationStatus.NO_OP);
        assertThat(survival.message()).isEqualTo(StatWipeAcknowledgements.AWAITING_OTHER_SERVERS);
        verify(harness.punishments, never()).patch(anyString(), anyInt(), any());

        assertThat(acknowledge("lobby").status()).isEqualTo(PunishmentOperationStatus.SUCCESS);
        verify(harness.punishments).patch(eq(WIPE), anyInt(), any());
    }

    @Test
    void anAcknowledgementOfAMissingPunishmentSettlesNothing() {
        assertThat(acknowledge("lobby").status()).isEqualTo(PunishmentOperationStatus.NOT_FOUND);

        verifyNoInteractions(deliveries);
    }

    @Test
    void aServerThatCouldNotWipeLeavesTheWipeDue() {
        harness.store(punishment(WIPE, NOW.minus(Duration.ofDays(2)), true));
        when(deliveries.settledBy(WIPE, "lobby")).thenReturn(true);

        PunishmentOperationResult failed = acknowledgements.acknowledge(server, WIPE,
            MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "lobby-key", "lobby"), null, false);

        assertThat(failed.status()).isEqualTo(PunishmentOperationStatus.NO_OP);
        assertThat(failed.success()).isFalse();
        assertThat(failed.message()).isEqualTo(StatWipeAcknowledgements.NOT_WIPED);
        verifyNoInteractions(deliveries);
        verify(harness.punishments, never()).patch(anyString(), anyInt(), any());

        assertThat(acknowledge("lobby").status()).isEqualTo(PunishmentOperationStatus.SUCCESS);
        verify(harness.punishments).patch(eq(WIPE), anyInt(), any());
    }

    @Test
    void theKeyNameWinsOverTheNameTheServerClaims() {
        harness.store(punishment(WIPE, NOW.minus(Duration.ofDays(2)), true));
        when(deliveries.settledBy(WIPE, "lobby")).thenReturn(true);

        PunishmentOperationResult result = acknowledgements.acknowledge(server, WIPE,
            MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "lobby-key", "lobby"), "spoofed", true);

        assertThat(result.status()).isEqualTo(PunishmentOperationStatus.SUCCESS);
        verify(deliveries).settledBy(WIPE, "lobby");
    }

    @Test
    void aServerWithoutANamedKeyIsKnownByTheNameItSends() {
        harness.store(punishment(WIPE, NOW.minus(Duration.ofDays(2)), true));
        when(deliveries.settledBy(WIPE, "paper")).thenReturn(true);

        assertThat(acknowledgements.acknowledge(server, WIPE, MinecraftCredential.instanceKey(), "paper", true).status())
            .isEqualTo(PunishmentOperationStatus.SUCCESS);
    }

    @Test
    void theServerIsSettledOutsideEveryWriteUnit() {
        harness.store(punishment(WIPE, NOW.minus(Duration.ofDays(2)), true));
        List<Boolean> settledInsideAWrite = new ArrayList<>();
        when(deliveries.settledBy(eq(WIPE), anyString())).thenAnswer(call -> {
            settledInsideAWrite.add(harness.unitOfWork.insideWrite());
            return true;
        });

        assertThat(acknowledge("lobby").status()).isEqualTo(PunishmentOperationStatus.SUCCESS);

        assertThat(settledInsideAWrite).containsExactly(false);
    }

    @Test
    void twoServersEachSettleOnlyTheirOwnDelivery() {
        StatWipeAcknowledgements tracked = new StatWipeAcknowledgements(
            StatWipeDeliveriesFixture.deliveredTo(harness.clock, WIPE, "lobby", "survival"), harness.mutations);
        harness.store(punishment(WIPE, NOW.minus(Duration.ofDays(2)), true));

        assertThat(acknowledge(tracked, "lobby").message()).isEqualTo(StatWipeAcknowledgements.AWAITING_OTHER_SERVERS);
        assertThat(acknowledge(tracked, "lobby").message()).isEqualTo(StatWipeAcknowledgements.AWAITING_OTHER_SERVERS);
        verify(harness.punishments, never()).patch(anyString(), anyInt(), any());

        assertThat(acknowledge(tracked, "survival").status()).isEqualTo(PunishmentOperationStatus.SUCCESS);
        verify(harness.punishments).patch(eq(WIPE), anyInt(), any());
    }

    @Test
    void aCompletionThatFailsIsFinishedByTheNextAcknowledgement() {
        StatWipeAcknowledgements tracked = new StatWipeAcknowledgements(
            StatWipeDeliveriesFixture.deliveredTo(harness.clock, WIPE, "lobby", "survival"), harness.mutations);
        harness.store(punishment(WIPE, NOW.minus(Duration.ofDays(2)), true));
        doThrow(new IllegalStateException("write failed")).doNothing()
            .when(harness.punishments).patch(eq(WIPE), anyInt(), any());

        assertThat(acknowledge(tracked, "survival").message()).isEqualTo(StatWipeAcknowledgements.AWAITING_OTHER_SERVERS);
        assertThatThrownBy(() -> acknowledge(tracked, "lobby")).isInstanceOf(IllegalStateException.class);

        assertThat(acknowledge(tracked, "lobby").status()).isEqualTo(PunishmentOperationStatus.SUCCESS);
        verify(harness.punishments, times(2)).patch(eq(WIPE), anyInt(), any());
    }

    private PunishmentOperationResult acknowledge(String serverName) {
        return acknowledge(acknowledgements, serverName);
    }

    private PunishmentOperationResult acknowledge(StatWipeAcknowledgements acknowledgements, String serverName) {
        return acknowledgements.acknowledge(server, WIPE,
            MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, serverName + "-key", serverName), null, true);
    }

    private void deliveredTo(String... serverNames) {
        Set<String> outstanding = new HashSet<>(List.of(serverNames));
        when(deliveries.settledBy(eq(WIPE), anyString())).thenAnswer(call -> {
            outstanding.remove(call.<String>getArgument(1).toLowerCase(Locale.ROOT));
            return outstanding.isEmpty();
        });
    }
}
