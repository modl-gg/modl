package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.http.request.StatWipeAcknowledgeRequest;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.function.LongSupplier;

final class LoginStatWipes {
    private final HttpClientHolder httpClientHolder;
    private final PluginLogger logger;
    private final FailedStatWipes failures = new FailedStatWipes();
    private final DelegatedStatWipes delegated;
    private volatile @Nullable StatWipeExecutor executor;

    LoginStatWipes(HttpClientHolder httpClientHolder, PluginLogger logger, LongSupplier clock) {
        this.httpClientHolder = httpClientHolder;
        this.logger = logger;
        this.delegated = new DelegatedStatWipes(clock);
    }

    void use(@Nullable StatWipeExecutor replacement) {
        executor = replacement;
    }

    boolean start(Collection<SyncResponse.PendingStatWipe> statWipes) {
        StatWipeExecutor current = executor;
        if (current == null) return false;
        StatWipeConditions conditions = current.attemptConditions();
        boolean started = false;
        for (SyncResponse.PendingStatWipe statWipe : statWipes) {
            if (failures.failedUnder(statWipe.getPunishmentId(), conditions)) {
                logger.debug("[stat-wipe] Not retrying for " + statWipe.getUsername() + " (punishment: "
                        + statWipe.getPunishmentId() + "): it failed and nothing it depends on has changed since");
                continue;
            }
            run(current, statWipe, conditions);
            if (delegated.overdue(statWipe.getPunishmentId())) {
                if (delegated.reportOverdue(statWipe.getPunishmentId())) warnThatItStaysPending(statWipe);
                continue;
            }
            started = true;
        }
        return started;
    }

    private void run(StatWipeExecutor current, SyncResponse.PendingStatWipe statWipe, StatWipeConditions conditions) {
        logger.debug("[stat-wipe] Executing for " + statWipe.getUsername() + " (punishment: " + statWipe.getPunishmentId() + ")");
        current.executeStatWipe(statWipe.getUsername(), statWipe.getMinecraftUuid(), statWipe.getPunishmentId(),
                (outcome, serverName) -> finished(statWipe, conditions, outcome, serverName));
    }

    private void finished(SyncResponse.PendingStatWipe statWipe, StatWipeConditions conditions, StatWipeOutcome outcome,
                          @Nullable String serverName) {
        if (outcome == StatWipeOutcome.FAILED) {
            failed(statWipe, conditions);
            return;
        }
        if (outcome == StatWipeOutcome.UNREACHABLE) {
            failed(statWipe, StatWipeConditions.NO_SERVERS);
            return;
        }
        failures.forget(statWipe.getPunishmentId());
        if (outcome == StatWipeOutcome.DELEGATED) {
            delegated.handedOver(statWipe.getPunishmentId());
            logger.debug("[stat-wipe] Handed to the servers behind this proxy for " + statWipe.getUsername()
                    + "; they acknowledge it themselves");
            return;
        }
        delegated.forget(statWipe.getPunishmentId());
        logger.debug("[stat-wipe] Completed for " + statWipe.getUsername() + " on " + serverName + ", acknowledging");
        httpClientHolder.getClient().acknowledgeStatWipe(
                new StatWipeAcknowledgeRequest(statWipe.getPunishmentId(), serverName, true))
                .exceptionally(throwable -> {
                    logger.warning("[stat-wipe] Failed to acknowledge for " + statWipe.getPunishmentId() + ": " + throwable.getMessage());
                    return null;
                });
    }

    private void failed(SyncResponse.PendingStatWipe statWipe, StatWipeConditions conditions) {
        delegated.forget(statWipe.getPunishmentId());
        failures.recordFailure(statWipe.getPunishmentId(), conditions);
        warnThatItStaysPending(statWipe);
    }

    private void warnThatItStaysPending(SyncResponse.PendingStatWipe statWipe) {
        logger.warning("[stat-wipe] Failed for " + statWipe.getUsername() + "; it stays pending without keeping the player out");
    }
}
