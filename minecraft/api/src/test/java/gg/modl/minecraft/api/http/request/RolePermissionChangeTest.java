package gg.modl.minecraft.api.http.request;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RolePermissionChangeTest {

    @Test
    void aChangeCarriesOnlyThePermissionsToggledInTheEditor() {
        RolePermissionChange change = RolePermissionChange.between(
                Arrays.asList("ticket.view.all", "ticket.reply.all", "punishment.view"),
                Arrays.asList("ticket.view.all", "punishment.view", "punishment.modify", "ticket.close.all"));

        assertEquals(Arrays.asList("punishment.modify", "ticket.close.all"), change.getGrant());
        assertEquals(Collections.singletonList("ticket.reply.all"), change.getRevoke());
        assertFalse(change.isEmpty());
    }

    @Test
    void togglingAPermissionBackLeavesNothingToSend() {
        RolePermissionChange change = RolePermissionChange.between(
                Arrays.asList("ticket.view.all", "punishment.view"),
                Arrays.asList("punishment.view", "ticket.view.all"));

        assertTrue(change.isEmpty());
        assertEquals(Collections.emptyList(), change.getGrant());
        assertEquals(Collections.emptyList(), change.getRevoke());
    }
}
