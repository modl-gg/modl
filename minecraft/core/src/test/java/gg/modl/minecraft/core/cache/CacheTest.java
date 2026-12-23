package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.api.VoiceScope;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.mute.MuteLedgers;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CacheTest {

    @Test
    void cachedStaffPermissionsAreNotChangedBySourceListMutation() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        UUID playerUuid = UUID.randomUUID();
        List<String> permissions = new ArrayList<>();
        permissions.add("modl.reports");

        cache.cacheStaffPermissions(playerUuid, "staff", "staff-id", "Moderator", null, permissions);
        permissions.clear();

        assertTrue(cache.hasPermission(playerUuid, "modl.reports"));
    }

    @Test
    void returnedPermissionListCannotMutateCache() throws Exception {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        UUID playerUuid = UUID.randomUUID();
        List<String> sourcePermissions = new ArrayList<>();
        sourcePermissions.add("modl.reports");

        cache.cacheStaffPermissions(playerUuid, "staff", "staff-id", "Moderator", null, sourcePermissions);

        List<String> cachedPermissions = reflectCachedPermissions(cache, playerUuid);

        assertThrows(UnsupportedOperationException.class, () -> cachedPermissions.add("modl.admin"));
        assertThrows(UnsupportedOperationException.class, () -> cachedPermissions.remove(0));
        assertThrows(UnsupportedOperationException.class, cachedPermissions::clear);
    }

    @Test
    void theStaffRoleComesFromThePermissionFeedFirst() {
        CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
        Cache cache = new Cache(registry);
        UUID playerUuid = UUID.randomUUID();
        registry.createProfile(playerUuid, PlayerConnection.of(new Object())).setStaffMember(activeStaff(playerUuid, "Helper"));

        cache.cacheStaffPermissions(playerUuid, "mod", "staff-id", "Moderator", null, Collections.<String>emptyList());

        assertEquals("Moderator", cache.getStaffRole(playerUuid));
    }

    @Test
    void theStaffRoleFallsBackToTheSyncedProfile() {
        CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
        Cache cache = new Cache(registry);
        UUID playerUuid = UUID.randomUUID();
        registry.createProfile(playerUuid, PlayerConnection.of(new Object())).setStaffMember(activeStaff(playerUuid, "Event Team"));

        assertEquals("Event Team", cache.getStaffRole(playerUuid));
    }

    @Test
    void aMissingOrBlankStaffRoleIsUnknown() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        UUID playerUuid = UUID.randomUUID();

        assertNull(cache.getStaffRole(playerUuid));

        cache.cacheStaffPermissions(playerUuid, "staff", "staff-id", "", null, Collections.<String>emptyList());

        assertNull(cache.getStaffRole(playerUuid));
    }

    private static SyncResponse.ActiveStaffMember activeStaff(UUID playerUuid, String role) {
        return new SyncResponse.ActiveStaffMember(playerUuid.toString(), "Staff", "staff", role, "staff-id",
                Collections.<String>emptyList(), true, null);
    }

    @Test
    void replacedPunishmentTypesAreAnUnmodifiableCopyUntilCleared() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        List<PunishmentTypesResponse.PunishmentTypeData> source = new ArrayList<>();
        source.add(type("Chat Abuse", 12));

        cache.replacePunishmentTypes(source);
        source.clear();

        List<PunishmentTypesResponse.PunishmentTypeData> cached = cache.getPunishmentTypes();
        assertNotNull(cached);
        assertEquals(1, cached.size());
        assertThrows(UnsupportedOperationException.class, cached::clear);

        cache.replacePunishmentTypes(Collections.singletonList(type("Cheating", 13)));
        assertEquals("Cheating", cache.getPunishmentTypes().get(0).getName());

        cache.clearPunishmentTypes();
        assertNull(cache.getPunishmentTypes());
    }

    private static PunishmentTypesResponse.PunishmentTypeData type(String name, int ordinal) {
        return new PunishmentTypesResponse.PunishmentTypeData(name, "GAMEPLAY", "", "", null, null, null, null, null,
                null, null, null, ordinal, ordinal, true, VoiceScope.UNKNOWN);
    }

    @SuppressWarnings("unchecked")
    private static List<String> reflectCachedPermissions(Cache cache, UUID playerUuid) throws Exception {
        Field cacheField = Cache.class.getDeclaredField("staffPermissionsCache");
        cacheField.setAccessible(true);
        Map<UUID, Cache.StaffPermissions> staffPermissionsCache =
                (Map<UUID, Cache.StaffPermissions>) cacheField.get(cache);
        return staffPermissionsCache.get(playerUuid).getPermissions();
    }
}
