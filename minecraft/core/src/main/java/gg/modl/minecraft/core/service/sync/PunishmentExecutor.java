package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.Modification;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.PunishmentAcknowledgeRequest;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.locale.PunishmentMessageContext;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;

import java.util.List;
import java.util.UUID;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.RecentIds;
import gg.modl.minecraft.core.util.Throwables;
import gg.modl.minecraft.core.util.Uuids;

class PunishmentExecutor {
    private static final int EXECUTED_PUNISHMENT_CAPACITY = 1024;

    private final Platform platform;
    private final HttpClientHolder httpClientHolder;
    private final Cache cache;
    private final PluginLogger logger;
    private final PunishmentMessageService punishmentMessages;
    private final boolean debugMode;
    private final RecentIds executed = new RecentIds(EXECUTED_PUNISHMENT_CAPACITY);

    PunishmentExecutor(Platform platform, HttpClientHolder httpClientHolder, Cache cache,
                       PluginLogger logger, PunishmentMessageService punishmentMessages, boolean debugMode) {
        this.platform = platform;
        this.httpClientHolder = httpClientHolder;
        this.cache = cache;
        this.logger = logger;
        this.punishmentMessages = punishmentMessages;
        this.debugMode = debugMode;
    }

    void processPendingPunishment(SyncResponse.PendingPunishment pending) {
        String playerUuid = pending.getMinecraftUuid();
        String username = pending.getUsername();
        SimplePunishment punishment = pending.getPunishment();

        if (debugMode) {
            logger.info(String.format("Processing pending punishment %s for %s - Type: '%s', Ordinal: %d, isBan: %s, isMute: %s, isKick: %s",
                    punishment.getId(), username, punishment.getType(), punishment.getOrdinal(),
                    punishment.isBan(), punishment.isMute(), punishment.isKick()));
        }

        UUID uuid = Uuids.parse(playerUuid);
        if (uuid == null) {
            logger.warning("Ignored punishment " + punishment.getId() + " for the invalid player id " + playerUuid);
            return;
        }
        platform.runOnMainThread(() -> {
            boolean reachesTarget = punishment.isKick() || isOnline(uuid);
            boolean success = isAlreadyEnforced(uuid, punishment) || carryOut(uuid, username, punishment);
            if (reachesTarget || !success) acknowledgePunishment(punishment.getId(), playerUuid, success);
        });
    }

    private boolean carryOut(UUID uuid, String username, SimplePunishment punishment) {
        boolean success = executePunishment(uuid, username, punishment);
        if (success) executed.markIfNew(punishment.getId());
        return success;
    }

    void reconcileInForce(List<SyncResponse.InForce> snapshot, HeldMutes atRequest) {
        if (snapshot.isEmpty()) return;
        platform.runOnMainThread(() -> {
            for (SyncResponse.InForce inForce : snapshot) reconcile(inForce, atRequest);
        });
    }

    void changeMuteChannels(MuteChannelChange change) {
        UUID uuid = Uuids.parse(change.getMinecraftUuid());
        if (uuid == null) return;
        platform.runOnMainThread(() -> {
            CachedProfile profile = cache.getPlayerProfile(uuid);
            if (profile != null) profile.mutes().changeChannels(change.getPunishmentId(), change.isChat(), change.isVoice());
        });
    }

    private void reconcile(SyncResponse.InForce inForce, HeldMutes atRequest) {
        UUID uuid = Uuids.parse(inForce.getMinecraftUuid());
        if (uuid == null) return;
        SimplePunishment ban = inForce.getBan();
        if (ban != null && !ban.isExpired() && isOnline(uuid) && !isAlreadyEnforced(uuid, ban)) {
            if (executeBan(uuid, inForce.getUsername(), ban)) executed.markIfNew(ban.getId());
        }
        CachedProfile profile = cache.getPlayerProfile(uuid);
        if (profile == null) return;
        List<SimplePunishment> arriving = profile.mutes().reconcile(atRequest.heldBy(uuid), inForce.getMutes());
        for (SimplePunishment mute : inForce.getMutes()) executed.markIfNew(mute.getId());
        for (SimplePunishment mute : arriving) notifyMuted(uuid, inForce.getUsername(), mute);
    }

    private boolean isOnline(UUID uuid) {
        AbstractPlayer player = platform.getAbstractPlayer(uuid);
        return player != null && player.isOnline();
    }

    private boolean isAlreadyEnforced(UUID uuid, SimplePunishment punishment) {
        if (executed.contains(punishment.getId())) return true;
        CachedProfile profile = cache.getPlayerProfile(uuid);
        return profile != null && profile.mutes().holds(punishment.getId());
    }

    void processModifiedPunishment(SyncResponse.ModifiedPunishment modified) {
        UUID uuid = Uuids.parse(modified.getMinecraftUuid());
        if (uuid == null) {
            logger.warning("Ignored a punishment change for the invalid player id " + modified.getMinecraftUuid());
            return;
        }
        SyncResponse.PunishmentWithModifications punishment = modified.getPunishment();
        SyncResponse.PunishmentOutcome outcome = punishment.getOutcome();
        boolean ended = outcome != null ? outcome.isEnded() : endsEnforcement(punishment.getModifications());
        platform.runOnMainThread(() -> {
            CachedProfile profile = cache.getPlayerProfile(uuid);
            if (profile == null) return;
            if (ended) profile.endPunishment(punishment.getId());
            else if (outcome != null) profile.changePunishmentExpiry(punishment.getId(), outcome.getExpiration());
            if (debugMode) logger.info("Applied a change of punishment " + punishment.getId() + " for " + modified.getUsername());
        });
    }

    private static boolean endsEnforcement(List<SyncResponse.PunishmentModification> modifications) {
        for (SyncResponse.PunishmentModification modification : modifications) {
            Modification.Type type = Modification.Type.fromName(modification.getType());
            if (type != null && type.endsEnforcement()) return true;
        }
        return false;
    }

    private boolean executePunishment(UUID uuid, String username, SimplePunishment punishment) {
        try {
            if (punishment.isBan()) return executeBan(uuid, username, punishment);
            if (punishment.isMute()) return executeMute(uuid, username, punishment);
            if (punishment.isKick()) return executeKick(uuid, username, punishment);

            logger.warning(String.format("Unknown punishment type for %s - Type: '%s', Ordinal: %d",
                    username, punishment.getType(), punishment.getOrdinal()));
            return false;
        } catch (Exception e) {
            logger.severe("Error executing punishment: " + e.getMessage());
            return false;
        }
    }

    private boolean executeMute(UUID uuid, String username, SimplePunishment punishment) {
        try {
            CachedProfile profile = cache.getPlayerProfile(uuid);
            if (profile != null) profile.mutes().apply(punishment);
            if (punishment.mutesChat() || punishment.mutesVoice()) notifyMuted(uuid, username, punishment);
            return true;
        } catch (Exception e) {
            logger.severe("Error executing mute: " + e.getMessage());
            return false;
        }
    }

    private void notifyMuted(UUID uuid, String username, SimplePunishment punishment) {
        AbstractPlayer player = platform.getAbstractPlayer(uuid);
        if (player != null && player.isOnline()) {
            platform.sendMessage(uuid, punishmentMessages.formatMuteMessage(punishment, PunishmentMessageContext.SYNC));
        }
        announce(username, punishment);
        if (debugMode) logger.info("Executed mute for " + username + ": " + punishment.getDescription());
    }

    private boolean executeBan(UUID uuid, String username, SimplePunishment punishment) {
        try {
            AbstractPlayer player = platform.getAbstractPlayer(uuid);
            if (player != null && player.isOnline()) {
                platform.kickPlayer(player, punishmentMessages.formatBanMessage(punishment, PunishmentMessageContext.SYNC));
            }
            announce(username, punishment);
            if (debugMode) logger.info("Executed ban for " + username + ": " + punishment.getDescription());
            return true;
        } catch (Exception e) {
            logger.severe("Error executing ban: " + e.getMessage());
            return false;
        }
    }

    private boolean executeKick(UUID uuid, String username, SimplePunishment punishment) {
        try {
            AbstractPlayer player = platform.getAbstractPlayer(uuid);
            if (player == null || !player.isOnline()) {
                if (debugMode) logger.info("Player " + username + " is not online, kick ignored");
                return true;
            }
            platform.kickPlayer(player, punishmentMessages.formatKickMessage(punishment, PunishmentMessageContext.SYNC));
            announce(username, punishment);
            if (debugMode) logger.info("Executed kick for " + username + ": " + punishment.getDescription());
            return true;
        } catch (Exception e) {
            logger.severe("Error executing kick: " + e.getMessage());
            return false;
        }
    }

    private void announce(String username, SimplePunishment punishment) {
        if (!punishment.isSilent()) platform.broadcast(punishmentMessages.formatPunishmentBroadcast(username, punishment));
    }

    private void acknowledgePunishment(String punishmentId, String playerUuid, boolean success) {
        PunishmentAcknowledgeRequest request = new PunishmentAcknowledgeRequest(punishmentId, playerUuid, success);

        httpClientHolder.getClient().acknowledgePunishment(request)
                .thenAccept(response -> {
                    if (debugMode) logger.info("Acknowledged punishment " + punishmentId + ": " + (success ? "SUCCESS" : "FAILED"));
                })
                .exceptionally(throwable -> {
                    Throwable cause = Throwables.rootCause(throwable);
                    if (cause instanceof PanelUnavailableException) {
                        logger.warning("Failed to acknowledge punishment " + punishmentId + ": Panel temporarily unavailable");
                    } else {
                        logger.warning("Failed to acknowledge punishment " + punishmentId + ": " + cause.getMessage());
                    }
                    return null;
                });
    }
}
