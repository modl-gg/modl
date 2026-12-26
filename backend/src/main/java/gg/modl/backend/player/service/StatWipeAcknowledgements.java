package gg.modl.backend.player.service;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.StatWipeDeliveries;
import gg.modl.backend.player.data.punishment.PunishmentOperationResult;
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
    static final String NOT_WIPED = "The server could not wipe the stats; the wipe stays due";

    private final StatWipeDeliveries deliveries;
    private final PunishmentMutationService mutations;

    public PunishmentOperationResult acknowledge(Server server, String punishmentId, MinecraftCredential credential,
                                                 @Nullable String claimedServerName, boolean wiped) {
        if (!wiped) {
            return PunishmentOperationResult.noOp(NOT_WIPED);
        }
        Optional<PunishmentOperationResult> refusal = mutations.statWipeRefusal(punishmentId);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        if (!deliveries.settledBy(punishmentId, credential.serverName(claimedServerName))) {
            return PunishmentOperationResult.noOp(AWAITING_OTHER_SERVERS);
        }
        return mutations.completeStatWipe(punishmentId);
    }
}
