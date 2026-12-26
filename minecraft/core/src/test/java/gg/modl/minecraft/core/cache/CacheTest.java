package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.core.mute.MuteLedgers;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    void whatIsKnownAboutAStaffMemberComesFromThePermissionFeed() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        UUID playerUuid = UUID.randomUUID();

        cache.cacheStaffPermissions(playerUuid, "mod", "staff-id", "Moderator", null, Collections.singletonList("ticket.view.all"));

        assertTrue(cache.isStaffMemberByPermissions(playerUuid));
        assertEquals("Moderator", cache.getStaffRole(playerUuid));
        assertEquals("mod", cache.getStaffDisplayName(playerUuid));
        assertEquals("staff-id", cache.getStaffId(playerUuid));
    }

    @Test
    void aStaffMemberWhoLeftTheFeedIsNoLongerStaff() {
        CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
        Cache cache = new Cache(registry);
        UUID playerUuid = UUID.randomUUID();
        registry.createProfile(playerUuid, PlayerConnection.of(new Object()));
        cache.cacheStaffPermissions(playerUuid, "mod", "staff-id", "Moderator", null, Collections.singletonList("ticket.view.all"));

        cache.retainStaff(Collections.<UUID>emptySet());

        assertFalse(cache.isStaffMemberByPermissions(playerUuid));
        assertFalse(cache.hasPermission(playerUuid, "ticket.view.all"));
        assertNull(cache.getStaffDisplayName(playerUuid));
        assertNull(cache.getStaffId(playerUuid));
    }

    @Test
    void aMissingOrBlankStaffRoleIsUnknown() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        UUID playerUuid = UUID.randomUUID();

        assertNull(cache.getStaffRole(playerUuid));

        cache.cacheStaffPermissions(playerUuid, "staff", "staff-id", "", null, Collections.<String>emptyList());

        assertNull(cache.getStaffRole(playerUuid));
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
