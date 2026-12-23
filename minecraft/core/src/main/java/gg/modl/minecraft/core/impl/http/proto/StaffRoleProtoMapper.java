package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.http.request.RolePermissionChange;
import gg.modl.minecraft.api.http.response.DashboardStatsResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.api.http.response.RolesListResponse;
import gg.modl.minecraft.api.http.response.StaffListResponse;
import gg.modl.minecraft.api.http.response.StaffPermissionsResponse;
import gg.modl.proto.modl.v1.MinecraftDashboardStatsResponse;
import gg.modl.proto.modl.v1.MinecraftPermission;
import gg.modl.proto.modl.v1.MinecraftRole;
import gg.modl.proto.modl.v1.MinecraftStaffPermissionsResponse;
import gg.modl.proto.modl.v1.MinecraftStaffSummaryResponse;
import gg.modl.proto.modl.v1.MinecraftUpdateStaffRoleRequest;
import gg.modl.minecraft.api.VoiceScope;
import gg.modl.proto.modl.v1.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.proto.modl.v1.StaffDisconnectRequest;
import gg.modl.proto.modl.v1.UpdateRolePermissionsRequest;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class StaffRoleProtoMapper {

    private StaffRoleProtoMapper() {
    }

    public static MinecraftUpdateStaffRoleRequest toUpdateStaffRoleRequest(String roleName, @Nullable String issuerId) {
        MinecraftUpdateStaffRoleRequest.Builder request = MinecraftUpdateStaffRoleRequest.newBuilder().setRole(roleName);
        if (issuerId != null) request.setIssuerId(issuerId);
        return request.build();
    }

    public static StaffDisconnectRequest toStaffDisconnectRequest(String minecraftUuid) {
        return StaffDisconnectRequest.newBuilder()
            .setMinecraftUuid(minecraftUuid)
            .build();
    }

    public static UpdateRolePermissionsRequest toUpdateRolePermissionsRequest(RolePermissionChange change, @Nullable String issuerId) {
        UpdateRolePermissionsRequest.Builder request = UpdateRolePermissionsRequest.newBuilder()
            .addAllGrant(change.getGrant())
            .addAllRevoke(change.getRevoke());
        if (issuerId != null) request.setIssuerId(issuerId);
        return request.build();
    }

    public static StaffListResponse toStaffListResponse(gg.modl.proto.modl.v1.StaffListResponse proto) {
        List<StaffListResponse.StaffEntry> staff = new ArrayList<>();
        proto.getStaffList().forEach(s -> staff.add(toStaffEntry(s)));
        return new StaffListResponse(staff, proto.getStatus());
    }

    private static StaffListResponse.StaffEntry toStaffEntry(MinecraftStaffSummaryResponse proto) {
        return new StaffListResponse.StaffEntry(
            proto.getId(),
            proto.getUsername(),
            proto.getRole(),
            proto.getMinecraftUuid(),
            proto.getMinecraftUsername(),
            proto.getLastServer(),
            ProtoConversions.instantFromMillis(proto.getLastSeen()),
            proto.getTotalPlaytimeMs(),
            proto.getPunishmentsIssuedCount(),
            proto.hasSuperAdmin() ? proto.getSuperAdmin() : null);
    }

    public static StaffPermissionsResponse toStaffPermissionsResponse(
        gg.modl.proto.modl.v1.StaffPermissionsListResponse proto) {
        List<StaffPermissionsResponse.StaffMember> members = new ArrayList<>();
        proto.getData().getStaffList().forEach(s -> members.add(toStaffMember(s)));
        return new StaffPermissionsResponse(
            new StaffPermissionsResponse.StaffData(members),
            proto.getStatus());
    }

    private static StaffPermissionsResponse.StaffMember toStaffMember(MinecraftStaffPermissionsResponse proto) {
        return new StaffPermissionsResponse.StaffMember(
            proto.getMinecraftUuid(),
            proto.getMinecraftUsername(),
            proto.getStaffUsername(),
            proto.getStaffId(),
            proto.getStaffRole(),
            new ArrayList<>(proto.getPermissionsList()),
            proto.hasSuperAdmin() ? proto.getSuperAdmin() : null);
    }

    public static RolesListResponse toRolesListResponse(gg.modl.proto.modl.v1.MinecraftRoleListResponse proto) {
        List<RolesListResponse.RoleEntry> roles = new ArrayList<>();
        proto.getRolesList().forEach(r -> roles.add(toRoleEntry(r)));
        List<RolesListResponse.PermissionEntry> catalog = new ArrayList<>();
        proto.getPermissionCatalogList().forEach(p -> catalog.add(toPermissionEntry(p)));
        return new RolesListResponse(roles, catalog, proto.getStatus());
    }

    private static RolesListResponse.PermissionEntry toPermissionEntry(MinecraftPermission proto) {
        return new RolesListResponse.PermissionEntry(
            proto.getId(),
            proto.getName(),
            proto.getCategory(),
            proto.hasParentId() ? proto.getParentId() : null,
            proto.getSuperAdminOnly());
    }

    private static RolesListResponse.RoleEntry toRoleEntry(MinecraftRole proto) {
        return new RolesListResponse.RoleEntry(
            proto.getId(),
            proto.getName(),
            proto.getDescription(),
            new ArrayList<>(proto.getPermissionsList()),
            proto.getIsDefault(),
            proto.getOrder(),
            proto.hasSuperAdmin() ? proto.getSuperAdmin() : null);
    }

    public static DashboardStatsResponse toDashboardStatsResponse(gg.modl.proto.modl.v1.MinecraftDashboardResponse proto) {
        MinecraftDashboardStatsResponse stats = proto.getStats();
        return new DashboardStatsResponse(
            new DashboardStatsResponse.Stats(
                stats.getUnresolvedReports(),
                stats.getUnresolvedTickets(),
                stats.getOnlineStaff(),
                stats.getOnlinePlayers(),
                stats.getActiveBans(),
                stats.getActiveMutes(),
                stats.getTotalActivePunishments(),
                stats.getTotalPlayers()),
            proto.getStatus());
    }

    public static PunishmentTypesResponse toPunishmentTypesResponse(gg.modl.proto.modl.v1.PunishmentTypesResponse proto) {
        List<PunishmentTypesResponse.PunishmentTypeData> types = new ArrayList<>();
        proto.getDataList().forEach(t -> types.add(toPunishmentTypeData(t)));
        return new PunishmentTypesResponse(types, proto.getStatus());
    }

    private static PunishmentTypesResponse.PunishmentTypeData toPunishmentTypeData(PunishmentTypeData proto) {
        return new PunishmentTypesResponse.PunishmentTypeData(
            proto.getName(),
            proto.getCategory(),
            proto.getStaffDescription(),
            proto.getPlayerDescription(),
            ProtoConversions.structToMap(proto.getDurations()),
            ProtoConversions.structToMap(proto.getPoints()),
            proto.hasCustomPoints() ? proto.getCustomPoints() : null,
            proto.hasCanBeAltBlocking() ? proto.getCanBeAltBlocking() : null,
            proto.hasCanBeStatWiping() ? proto.getCanBeStatWiping() : null,
            proto.hasSingleSeverityPunishment() ? proto.getSingleSeverityPunishment() : null,
            proto.hasPermanentUntilSkinChange() ? proto.getPermanentUntilSkinChange() : null,
            proto.hasPermanentUntilUsernameChange() ? proto.getPermanentUntilUsernameChange() : null,
            proto.getId(),
            proto.getOrdinal(),
            proto.getIsCustomizable(),
            voiceScopeOf(proto.getVoiceScope()));
    }

    private static VoiceScope voiceScopeOf(gg.modl.proto.modl.v1.VoiceScope scope) {
        switch (scope) {
            case VOICE_SCOPE_CHAT:
                return VoiceScope.CHAT;
            case VOICE_SCOPE_CHAT_AND_VOICE:
                return VoiceScope.CHAT_AND_VOICE;
            case VOICE_SCOPE_VOICE:
                return VoiceScope.VOICE;
            default:
                return VoiceScope.UNKNOWN;
        }
    }
}
