package gg.modl.minecraft.core.staff;

import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.mute.MuteLedgers;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SuperAdminRoleTest {

    @Test
    void theBackendFlagDecidesWhateverTheRoleIsCalled() {
        assertTrue(SuperAdminRole.is(true, "Owner"));
        assertFalse(SuperAdminRole.is(false, "Super Admin"));
    }

    @Test
    void theNameDecidesOnlyWhenAnOlderBackendSendsNoFlag() {
        assertTrue(SuperAdminRole.is(null, "Super Admin"));
        assertTrue(SuperAdminRole.is(null, "super admin"));
        assertFalse(SuperAdminRole.is(null, "Admin"));
        assertFalse(SuperAdminRole.is(null, null));
    }

    @Test
    void aRenamedSuperAdminRoleKeepsEveryPermission() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        UUID owner = UUID.randomUUID();
        UUID impostor = UUID.randomUUID();
        cache.cacheStaffPermissions(owner, "Owner", "staff-0", "Owner", true, Collections.<String>emptyList());
        cache.cacheStaffPermissions(impostor, "Mod", "staff-1", "Super Admin", false, Collections.<String>emptyList());

        assertTrue(cache.hasPermission(owner, "modl.admin"));
        assertFalse(cache.hasPermission(impostor, "modl.admin"));
    }
}
