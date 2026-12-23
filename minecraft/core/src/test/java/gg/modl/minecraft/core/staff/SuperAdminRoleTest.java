package gg.modl.minecraft.core.staff;

import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SuperAdminRoleTest {

    @Test
    void theRoleIdDecidesWhateverTheRoleIsCalled() {
        assertTrue(SuperAdminRole.is("super-admin", "Owner"));
        assertFalse(SuperAdminRole.is("custom-role", "Super Admin"));
        assertFalse(SuperAdminRole.is("super-admin-helper", "Helper"));
    }

    @Test
    void theNameDecidesOnlyWhenAnOlderBackendSendsNoRoleId() {
        assertTrue(SuperAdminRole.is(null, "Super Admin"));
        assertTrue(SuperAdminRole.is("", "super admin"));
        assertFalse(SuperAdminRole.is(null, "Admin"));
        assertFalse(SuperAdminRole.is(null, null));
    }

    @Test
    void aRenamedSuperAdminRoleKeepsEveryPermission() {
        Cache cache = new Cache(new CachedProfileRegistry());
        UUID owner = UUID.randomUUID();
        UUID impostor = UUID.randomUUID();
        cache.cacheStaffPermissions(owner, "Owner", "staff-0", "Owner", SuperAdminRole.ID, Collections.<String>emptyList());
        cache.cacheStaffPermissions(impostor, "Mod", "staff-1", "Super Admin", "moderator", Collections.<String>emptyList());

        assertTrue(cache.hasPermission(owner, "modl.admin"));
        assertFalse(cache.hasPermission(impostor, "modl.admin"));
    }
}
