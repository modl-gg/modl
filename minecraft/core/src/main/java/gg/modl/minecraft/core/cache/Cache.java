package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.core.staff.SuperAdminRole;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RequiredArgsConstructor
public class Cache {
    private static final long TEXTURE_TTL_MS = 10 * 60 * 1000;
    private static final int TEXTURE_CACHE_MAX_SIZE = 500;

    @Getter private final CachedProfileRegistry registry;
    @Getter private final PlayerCooldowns cooldowns = new PlayerCooldowns(System::currentTimeMillis);
    private final Map<UUID, StaffPermissions> staffPermissionsCache = new ConcurrentHashMap<>();
    private final Object skinTextureLock = new Object();
    private final Map<UUID, CachedTexture> skinTextureCache =
            new LinkedHashMap<UUID, CachedTexture>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, CachedTexture> eldest) {
                    return size() > TEXTURE_CACHE_MAX_SIZE;
                }
            };
    private volatile Map<Integer, String> punishmentTypeItems = Collections.emptyMap();

    public Map<Integer, String> getPunishmentTypeItems() {
        return punishmentTypeItems;
    }

    public void setPunishmentTypeItems(@Nullable Map<Integer, String> items) {
        this.punishmentTypeItems = items == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(items));
    }

    public @Nullable CachedProfile getPlayerProfile(UUID uuid) {
        return registry.getProfile(uuid);
    }

    public void setOffline(UUID playerUuid) {
        synchronized (skinTextureLock) {
            skinTextureCache.remove(playerUuid);
        }
    }

    public void cacheSkinTexture(UUID playerUuid, @Nullable String textureValue) {
        if (textureValue == null) return;
        synchronized (skinTextureLock) {
            skinTextureCache.put(playerUuid, new CachedTexture(textureValue, System.currentTimeMillis()));
        }
    }

    public @Nullable String getSkinTexture(UUID playerUuid) {
        synchronized (skinTextureLock) {
            CachedTexture entry = skinTextureCache.get(playerUuid);
            if (entry == null) return null;
            if (entry.isExpired(System.currentTimeMillis())) {
                skinTextureCache.remove(playerUuid);
                return null;
            }
            return entry.value;
        }
    }

    @AllArgsConstructor
    private static class CachedTexture {
        final String value;
        final long cachedAt;

        private boolean isExpired(long now) {
            return now - cachedAt > TEXTURE_TTL_MS;
        }
    }

    public @Nullable String getStaffDisplayName(UUID playerUuid) {
        StaffPermissions staff = staffPermissionsCache.get(playerUuid);
        if (staff == null || staff.getStaffUsername() == null || staff.getStaffUsername().isEmpty()) return null;
        return staff.getStaffUsername();
    }

    public @Nullable String getStaffId(UUID playerUuid) {
        StaffPermissions staff = staffPermissionsCache.get(playerUuid);
        return staff == null ? null : staff.getStaffId();
    }

    public String getDisplayName(UUID playerUuid, String fallback) {
        String panelName = getStaffDisplayName(playerUuid);
        return panelName != null ? panelName : fallback;
    }

    public boolean hasPermission(UUID playerUuid, String permission) {
        StaffPermissions staff = staffPermissionsCache.get(playerUuid);
        return staff != null && (staff.isSuperAdmin() || staff.getPermissions().contains(permission));
    }

    public boolean hasAnyPermissionWithPrefix(UUID playerUuid, String prefix) {
        StaffPermissions staff = staffPermissionsCache.get(playerUuid);
        if (staff == null) return false;
        if (staff.isSuperAdmin()) return true;
        for (String held : staff.getPermissions())
            if (held.startsWith(prefix)) return true;
        return false;
    }

    public void cacheStaffPermissions(UUID playerUuid, String staffUsername, String staffId, String staffRole,
                                      @Nullable Boolean superAdmin, List<String> permissions) {
        List<String> cachedPermissions = Collections.unmodifiableList(new ArrayList<>(permissions));
        staffPermissionsCache.put(playerUuid, new StaffPermissions(staffUsername, staffId, staffRole, superAdmin, cachedPermissions));
    }

    public void retainStaff(Set<UUID> currentStaff) {
        staffPermissionsCache.keySet().retainAll(currentStaff);
    }

    public boolean isStaffMemberByPermissions(UUID playerUuid) {
        return staffPermissionsCache.containsKey(playerUuid);
    }

    public @Nullable String getStaffRole(UUID playerUuid) {
        StaffPermissions staff = staffPermissionsCache.get(playerUuid);
        if (staff == null || staff.getStaffRole() == null || staff.getStaffRole().isEmpty()) return null;
        return staff.getStaffRole();
    }

    public void endPunishment(String punishmentId) {
        for (CachedProfile profile : registry.getAllProfiles()) profile.endPunishment(punishmentId);
    }

    @Getter @RequiredArgsConstructor
    public static class StaffPermissions {
        private final String staffUsername, staffId, staffRole;
        private final @Nullable Boolean superAdmin;
        private final List<String> permissions;

        public boolean isSuperAdmin() {
            return SuperAdminRole.is(superAdmin, staffRole);
        }
    }
}
