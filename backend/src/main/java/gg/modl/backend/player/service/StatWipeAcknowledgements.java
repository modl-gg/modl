package gg.modl.backend.player.service;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.StatWipeDeliveries;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationResult;
import gg.modl.backend.server.data.Server;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StatWipeAcknowledgements {
    private final StatWipeDeliveries deliveries;
    private final PunishmentMutationService mutations;

    public PunishmentOperationResult acknowledge(Server server, String punishmentId, MinecraftCredential credential,
                                                 @Nullable String claimedServerName) {
        String serverName = credential.serverName(claimedServerName);
        return mutations.acknowledgeStatWipe(server, punishmentId,
            () -> deliveries.settledBy(punishmentId, serverName));
    }
}
