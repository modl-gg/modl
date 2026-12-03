package gg.modl.minecraft.core.impl.http.proto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import gg.modl.proto.modl.v1.MinecraftUpdateStaffRoleRequest;
import gg.modl.proto.modl.v1.UpdateRolePermissionsRequest;
import java.util.Arrays;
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
        UpdateRolePermissionsRequest request =
            StaffRoleProtoMapper.toUpdateRolePermissionsRequest(Arrays.asList("ticket.view.all", "punishment.view"), "staff-1");

        assertEquals(Arrays.asList("ticket.view.all", "punishment.view"), request.getPermissionsList());
        assertEquals("staff-1", request.getIssuerId());
        assertFalse(request.getConsole());
    }

    @Test
    void aViewerWithoutAStaffIdSendsNoIssuer() {
        assertFalse(StaffRoleProtoMapper.toUpdateStaffRoleRequest("Moderator", null).hasIssuerId());
        assertFalse(StaffRoleProtoMapper.toUpdateRolePermissionsRequest(Arrays.asList("ticket.view.all"), null).hasIssuerId());
    }
}
