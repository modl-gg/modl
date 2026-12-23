package gg.modl.minecraft.api.http.response;

import gg.modl.minecraft.api.SimplePunishment;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Getter @NoArgsConstructor @AllArgsConstructor
public class SyncResponse {
    private String timestamp;
    private SyncData data;

    @Getter @Builder @NoArgsConstructor @AllArgsConstructor
    public static class SyncData {
        private List<PendingPunishment> pendingPunishments;
        private List<ModifiedPunishment> recentlyModifiedPunishments;
        private List<PlayerNotification> playerNotifications;
        private List<ActiveStaffMember> activeStaffMembers;
        private List<StaffNotification> staffNotifications;
        private List<Staff2faVerification> staff2faVerifications;
        private @Nullable Long staffPermissionsUpdatedAt, punishmentTypesUpdatedAt;
        private @Nullable String panelUrl;
        private @Nullable List<InForce> inForce;
    }

    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class InForce {
        private String minecraftUuid, username;
        private @Nullable SimplePunishment ban, mute, voiceMute;
        private List<SimplePunishment> mutes;

        public List<SimplePunishment> heldMutes() {
            Map<String, SimplePunishment> byId = new LinkedHashMap<>();
            for (SimplePunishment held : mutes) byId.put(held.getId(), held);
            addIfAbsent(byId, mute);
            addIfAbsent(byId, voiceMute);
            return new ArrayList<>(byId.values());
        }

        private static void addIfAbsent(Map<String, SimplePunishment> byId, @Nullable SimplePunishment held) {
            if (held != null && (held.mutesChat() || held.mutesVoice()) && !byId.containsKey(held.getId())) {
                byId.put(held.getId(), held);
            }
        }
    }

    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class PendingPunishment {
        private String minecraftUuid, username;
        private SimplePunishment punishment;
    }

    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class ModifiedPunishment {
        private String minecraftUuid, username;
        private PunishmentWithModifications punishment;
    }

    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class PunishmentWithModifications {
        private String id;
        private List<PunishmentModification> modifications;
    }

    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class PunishmentModification {
        private String type;
        private @Nullable Long timestamp, effectiveDuration;
    }

    @Getter @AllArgsConstructor
    public static class PlayerNotification {
        private final String id, message;
        private final PlayerNotificationType type;
        private final @Nullable String targetPlayerUuid;
        private final @Nullable WarningNotice warning;
        private final @Nullable TicketNotice ticket;
        private final @Nullable Long timestamp;
    }

    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class ActiveStaffMember {
        private String minecraftUuid, minecraftUsername, staffUsername, staffRole, staffId;
        private List<String> permissions;
        private @Nullable Boolean twoFactorSessionValid;
        private @Nullable Boolean superAdmin;
    }

    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class StaffNotification {
        private String id, type, message;
        private @Nullable Map<String, Object> data;
        private @Nullable Long timestamp;
    }

    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class PendingStatWipe {
        private String minecraftUuid, username, punishmentId;
    }

    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class Staff2faVerification {
        private String minecraftUuid;
        private @Nullable String ip;
    }
}
