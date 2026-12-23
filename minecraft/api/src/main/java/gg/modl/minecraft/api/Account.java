package gg.modl.minecraft.api;

import com.google.gson.annotations.SerializedName;
import gg.modl.minecraft.api.http.response.SyncResponse;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

@Getter @NoArgsConstructor @AllArgsConstructor
public class Account {
    private @SerializedName("_id") String id;

    private @SerializedName("minecraftUuid") UUID minecraftUuid;

    private @SerializedName("usernames") List<Username> usernames;

    private @SerializedName("notes") List<Note> notes;

    private @SerializedName("ipAddresses") List<IPAddress> ipList;

    private @SerializedName("punishments") List<Punishment> punishments;

    private @SerializedName("pendingNotifications") List<SyncResponse.PlayerNotification> pendingNotifications;

    private @Nullable @SerializedName("data") Map<String, Object> data;

    public List<Username> getUsernames() {
        return usernames != null ? usernames : Collections.emptyList();
    }

    public @Nullable String currentUsername() {
        List<Username> known = getUsernames();
        return known.isEmpty() ? null : known.get(known.size() - 1).getUsername();
    }

    public String currentUsernameOr(String fallback) {
        String current = currentUsername();
        return current != null ? current : fallback;
    }

    public List<Note> getNotes() {
        return notes != null ? notes : Collections.emptyList();
    }

    public List<IPAddress> getIpList() {
        return ipList != null ? ipList : Collections.emptyList();
    }

    public List<Punishment> getPunishments() {
        return punishments != null ? punishments : Collections.emptyList();
    }

    public boolean hasActiveBan() {
        return hasActive(Punishment::isBanType);
    }

    public boolean hasActiveMute() {
        return hasActive(Punishment::isMuteType);
    }

    private boolean hasActive(Predicate<Punishment> kind) {
        for (Punishment punishment : getPunishments()) {
            if (punishment.isActive() && kind.test(punishment)) return true;
        }
        return false;
    }

    public Map<String, Object> getData() {
        return data != null ? data : Collections.emptyMap();
    }

    @Getter @NoArgsConstructor @AllArgsConstructor
    public static class Username {
        private @SerializedName("username") String username;

        private @Nullable @SerializedName("date") Instant date;
    }
}
