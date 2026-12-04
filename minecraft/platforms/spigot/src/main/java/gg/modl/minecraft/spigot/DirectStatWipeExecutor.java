package gg.modl.minecraft.spigot;

import gg.modl.minecraft.core.service.sync.StatWipeConditions;
import gg.modl.minecraft.core.service.sync.StatWipeExecutor;
import gg.modl.minecraft.core.service.sync.StatWipeOutcome;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.spigot.features.ServerFeaturesComponent;
import gg.modl.minecraft.features.statwipe.StatWipeHandler;
import lombok.RequiredArgsConstructor;

import java.util.UUID;

@RequiredArgsConstructor
public class DirectStatWipeExecutor implements StatWipeExecutor {
    private final ServerFeaturesComponent featuresComponent;
    private final String serverName;
    private final PluginLogger logger;

    @Override
    public void executeStatWipe(String username, String uuid, String punishmentId, StatWipeCallback callback) {
        UUID playerId;
        try {
            playerId = UUID.fromString(uuid);
        } catch (IllegalArgumentException malformed) {
            logger.warning("[stat-wipe] Skipped a stat wipe with an invalid player id");
            callback.onComplete(StatWipeOutcome.FAILED, serverName);
            return;
        }
        dispatchStatWipeOnMainThread(featuresComponent.getStatWipeHandler(), username, playerId, punishmentId, callback);
    }

    @Override
    public StatWipeConditions attemptConditions() {
        return StatWipeConditions.of(featuresComponent.getStatWipeHandler().commands());
    }

    private void dispatchStatWipeOnMainThread(StatWipeHandler handler, String username, UUID uuid,
                                              String punishmentId, StatWipeCallback callback) {
        featuresComponent.getScheduler().runOnMainThread(() -> {
            boolean success = handler.execute(username, uuid, punishmentId);
            callback.onComplete(success ? StatWipeOutcome.EXECUTED : StatWipeOutcome.FAILED, serverName);
        });
    }
}
