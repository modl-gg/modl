package gg.modl.minecraft.core.impl.http.proto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import gg.modl.minecraft.api.http.request.RolePermissionChange;
import gg.modl.proto.modl.v1.MinecraftUpdateStaffRoleRequest;
import gg.modl.proto.modl.v1.UpdateRolePermissionsRequest;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class StaffRoleIssuerMappingTest {

    @Test
    void aStaffRoleChangeNamesTheIssuerInTheBody() {
        MinecraftUpdateStaffRoleRequest request = StaffRoleProtoMapper.toUpdateStaffRoleRequest("Moderator", "staff-1");

        assertEquals("Moderator", request.getRole());
        assertEquals("staff-1", request.getIssuerId());
        assertFalse(request.getConsole());
    }

    @Test
    void aRolePermissionChangeNamesTheIssuerInTheBody() {
        UpdateRolePermissionsRequest request = StaffRoleProtoMapper.toUpdateRolePermissionsRequest(
            RolePermissionChange.between(Arrays.asList("ticket.view.all", "ticket.reply.all"),
                Arrays.asList("ticket.view.all", "punishment.view")), "staff-1");

        assertEquals(Collections.singletonList("punishment.view"), request.getGrantList());
        assertEquals(Collections.singletonList("ticket.reply.all"), request.getRevokeList());
        assertEquals("staff-1", request.getIssuerId());
        assertFalse(request.getConsole());
    }

    @Test
    void aViewerWithoutAStaffIdSendsNoIssuer() {
        assertFalse(StaffRoleProtoMapper.toUpdateStaffRoleRequest("Moderator", null).hasIssuerId());
        assertFalse(StaffRoleProtoMapper.toUpdateRolePermissionsRequest(
            RolePermissionChange.between(Collections.<String>emptyList(), Arrays.asList("ticket.view.all")), null).hasIssuerId());
    }
}
