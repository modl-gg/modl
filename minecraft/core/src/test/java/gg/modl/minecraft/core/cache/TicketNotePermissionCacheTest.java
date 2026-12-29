package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.staff.Permissions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketNotePermissionCacheTest {
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final UUID staff = UUID.randomUUID();

    @Test
    void onlyTheEffectivePermissionsTheBackendSentAreGranted() {
        cache.cacheStaffPermissions(staff, "Helper", "staff-1", "Helper", null,
                Arrays.asList(Permissions.TICKET_VIEW_ALL, "ticket.reply.all", "ticket.manage"));

        assertFalse(cache.hasPermission(staff, "ticket.view.all.notes"));
        assertFalse(cache.hasPermission(staff, "ticket.reply.all.notes"));
        assertFalse(cache.hasPermission(staff, "ticket.manage.tags"));
        assertTrue(cache.hasPermission(staff, "ticket.manage"));
    }

    @Test
    void theNotePermissionsAreGrantedWhenHeld() {
        cache.cacheStaffPermissions(staff, "Mod", "staff-2", "Moderator", null,
                Arrays.asList("ticket.view.all.notes", "ticket.reply.all.notes"));

        assertTrue(cache.hasPermission(staff, "ticket.view.all.notes"));
        assertTrue(cache.hasPermission(staff, "ticket.reply.all.notes"));
    }
}
