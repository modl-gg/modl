package gg.modl.backend.player.service;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.StatWipeDeliveries;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationResult;
import gg.modl.backend.player.service.PunishmentQueryService.PunishmentOperationStatus;
import gg.modl.backend.server.data.Server;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StatWipeAcknowledgements {
    static final String AWAITING_OTHER_SERVERS =
        "Stat wipe acknowledged by this server, other servers have not finished it yet";

    private final StatWipeDeliveries deliveries;
    private final PunishmentMutationService mutations;

    public PunishmentOperationResult acknowledge(Server server, String punishmentId, MinecraftCredential credential,
                                                 @Nullable String claimedServerName) {
        Optional<PunishmentOperationResult> refusal = mutations.statWipeRefusal(punishmentId);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        if (!deliveries.settledBy(punishmentId, credential.serverName(claimedServerName))) {
            return new PunishmentOperationResult(PunishmentOperationStatus.NO_OP, AWAITING_OTHER_SERVERS, false, 0);
        }
        return mutations.completeStatWipe(punishmentId);
    }
}
