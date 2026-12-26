package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.Staff2faService;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

class StaffSyncProcessor {
    private final Platform platform;
    private final Cache cache;
    private final PluginLogger logger;
    private final LocaleManager localeManager;
    private final Staff2faService staff2faService;

    StaffSyncProcessor(Platform platform, Cache cache, PluginLogger logger, LocaleManager localeManager,
                       Staff2faService staff2faService) {
        this.platform = platform;
        this.cache = cache;
        this.logger = logger;
        this.localeManager = localeManager;
        this.staff2faService = staff2faService;
    }

    void processActiveStaff(List<SyncResponse.ActiveStaffMember> staffMembers, Map<UUID, @Nullable String> reportedIps) {
        for (SyncResponse.ActiveStaffMember staffMember : staffMembers) processActiveStaffMember(staffMember, reportedIps);
    }

    private void processActiveStaffMember(SyncResponse.ActiveStaffMember staffMember, Map<UUID, @Nullable String> reportedIps) {
        try {
            UUID uuid = UUID.fromString(staffMember.getMinecraftUuid());
            AbstractPlayer player = platform.getAbstractPlayer(uuid);

            if (player != null && player.isOnline()) {
                handle2faForStaffMember(uuid, player, staffMember, reportedIps.get(uuid));
            }
        } catch (Exception e) {
            logger.warning("Error processing staff member data: " + e.getMessage());
        }
    }

    private void handle2faForStaffMember(UUID uuid, AbstractPlayer player, SyncResponse.ActiveStaffMember staffMember,
                                         @Nullable String reportedIp) {
        if (staff2faService == null || !staff2faService.isEnabled()) return;
        if (!staff2faService.isAwaitingVerification(uuid)) return;

        if (Boolean.TRUE.equals(staffMember.getTwoFactorSessionValid())
                && staff2faService.verifyConnection(uuid, reportedIp, player.getIpAddress())) {
            platform.sendMessage(uuid, localeManager.text("staff_2fa.auto_verified"));
            broadcastStaffJoin(uuid, player);
        } else {
            if (staff2faService.markNotified(uuid)) {
                platform.sendMessage(uuid, localeManager.text("staff_2fa.not_verified"));
            }
        }
    }

    private void broadcastStaffJoin(UUID uuid, AbstractPlayer player) {
        String inGameName = player.getUsername();
        String panelName = cache.getStaffDisplayName(uuid);
        if (panelName == null) panelName = inGameName;
        platform.staffBroadcast(localeManager.text("staff_notifications.join",
                mapOf("staff", panelName, "in-game-name", inGameName, "server", platform.getServerName())));
    }
}
