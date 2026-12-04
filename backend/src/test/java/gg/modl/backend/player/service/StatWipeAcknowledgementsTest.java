package gg.modl.backend.player.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.StatWipeDeliveries;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationResult;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationStatus;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.TestServers;
import org.junit.jupiter.api.Test;

class StatWipeAcknowledgementsTest {
    private static final PunishmentOperationResult MARKED_DONE =
        new PunishmentOperationResult(PunishmentOperationStatus.SUCCESS, "Stat wipe acknowledged", true, 1);

    private final StatWipeDeliveries deliveries = mock(StatWipeDeliveries.class);
    private final PunishmentMutationService mutations = mock(PunishmentMutationService.class);
    private final StatWipeAcknowledgements acknowledgements = new StatWipeAcknowledgements(deliveries, mutations);
    private final Server server = TestServers.server("Server", "owner@example.com");

    @Test
    void anAcknowledgementWhileAnotherServerHasNotFinishedLeavesTheWipePending() {
        when(deliveries.settledBy("p1", "survival")).thenReturn(false);

        PunishmentOperationResult result = acknowledgements.acknowledge(server, "p1",
            new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, "survival-key", "survival"), "lobby");

        assertThat(result.status()).isEqualTo(PunishmentOperationStatus.NO_OP);
        assertThat(result.message()).isEqualTo(StatWipeAcknowledgements.AWAITING_OTHER_SERVERS);
        verifyNoInteractions(mutations);
    }

    @Test
    void theLastServerToFinishMarksTheWipeDone() {
        when(deliveries.settledBy("p1", "lobby")).thenReturn(true);
        when(mutations.acknowledgeStatWipe(server, "p1")).thenReturn(MARKED_DONE);

        PunishmentOperationResult result = acknowledgements.acknowledge(server, "p1",
            new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, "lobby-key", "lobby"), "spoofed");

        assertThat(result).isEqualTo(MARKED_DONE);
        verify(mutations).acknowledgeStatWipe(server, "p1");
    }

    @Test
    void aServerWithoutANamedKeyIsKnownByTheNameItSends() {
        when(deliveries.settledBy("p1", "paper")).thenReturn(true);
        when(mutations.acknowledgeStatWipe(server, "p1")).thenReturn(MARKED_DONE);

        assertThat(acknowledgements.acknowledge(server, "p1", MinecraftCredential.instanceKey(), "paper"))
            .isEqualTo(MARKED_DONE);
    }
}
