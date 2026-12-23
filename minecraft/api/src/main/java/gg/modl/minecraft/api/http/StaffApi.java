package gg.modl.minecraft.api.http;

import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.RolePermissionChange;
import gg.modl.minecraft.api.http.response.RolesListResponse;
import gg.modl.minecraft.api.http.response.Staff2faTokenResponse;
import gg.modl.minecraft.api.http.response.StaffListResponse;
import gg.modl.minecraft.api.http.response.StaffPermissionsResponse;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

public interface StaffApi {

    CompletableFuture<StaffPermissionsResponse> getStaffPermissions();

    CompletableFuture<StaffListResponse> getStaffList();

    CompletableFuture<Void> reportStaffDisconnect(String minecraftUuid);

    CompletableFuture<Void> updateStaffRole(String staffId, String roleName, @Nullable String issuerId);

    CompletableFuture<RolesListResponse> getRoles();

    CompletableFuture<Void> updateRolePermissions(String roleId, RolePermissionChange change, @Nullable String issuerId);

    CompletableFuture<Staff2faTokenResponse> generateStaff2faToken(String minecraftUuid, String ip);

    CompletableFuture<Void> watchPlayer(String minecraftUuid, int hours, String reason, ActionIssuer issuer);
}
