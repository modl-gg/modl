package gg.modl.backend.role.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gg.modl.backend.infrastructure.exception.ValidationException;
import java.util.List;
import org.junit.jupiter.api.Test;

class RolePermissionChangeTest {

    @Test
    void aChangeAppliesOnlyItsOwnGrantsAndRevocationsToTheCurrentPermissions() {
        RolePermissionChange change = RolePermissionChange.of(List.of("ticket.close.all"), List.of("ticket.reply.all"));

        assertEquals(List.of("ticket.view.all", "punishment.modify", "ticket.close.all"),
            change.applyTo(List.of("ticket.view.all", "ticket.reply.all", "punishment.modify")));
    }

    @Test
    void grantingAHeldPermissionOrRevokingAMissingOneKeepsTheCurrentPermissions() {
        RolePermissionChange change = RolePermissionChange.of(List.of("punishment.modify"), List.of("ticket.reply.all"));

        assertEquals(List.of("ticket.view.all", "punishment.modify"),
            change.applyTo(List.of("ticket.view.all", "punishment.modify")));
    }

    @Test
    void anEmptyChangeKeepsTheCurrentPermissions() {
        assertEquals(List.of("ticket.view.all"),
            RolePermissionChange.of(List.of(), List.of()).applyTo(List.of("ticket.view.all")));
    }

    @Test
    void aPermissionCannotBeGrantedAndRevokedAtOnce() {
        assertThrows(ValidationException.class,
            () -> RolePermissionChange.of(List.of("ticket.view.all"), List.of("ticket.view.all")));
    }
}
