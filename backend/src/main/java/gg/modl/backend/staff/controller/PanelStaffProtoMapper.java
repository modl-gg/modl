package gg.modl.backend.staff.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.nullToEmpty;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalEpochMillis;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalString;

import gg.modl.backend.staff.dto.request.AssignMinecraftPlayerRequest;
import gg.modl.backend.staff.dto.request.InviteStaffRequest;
import gg.modl.backend.staff.dto.response.InviteResultResponse;
import gg.modl.backend.staff.dto.response.StaffResponse;
import gg.modl.backend.staff.service.StaffDirectory;
import gg.modl.proto.modl.v1.GrantableRole;
import gg.modl.proto.modl.v1.InviteResultResponse.FailedInvite;
import gg.modl.proto.modl.v1.InviteResultResponse.InviteLink;
import gg.modl.proto.modl.v1.PanelStaffListResponse;
import gg.modl.proto.modl.v1.StaffMemberAction;
import gg.modl.proto.modl.v1.StaffMemberKind;
import gg.modl.proto.modl.v1.StaffMutationResponse;
import org.jspecify.annotations.Nullable;
import java.util.List;

final class PanelStaffProtoMapper {
    private PanelStaffProtoMapper() {
    }

    static InviteStaffRequest toInviteStaffRequest(gg.modl.proto.modl.v1.InviteStaffRequest request) {
        return new InviteStaffRequest(
            request.hasEmail() ? request.getEmail() : null,
            request.getEmailsList().isEmpty() ? null : List.copyOf(request.getEmailsList()),
            request.getRole()
        );
    }

    static AssignMinecraftPlayerRequest toAssignMinecraftPlayerRequest(gg.modl.proto.modl.v1.AssignMinecraftPlayerRequest request) {
        return new AssignMinecraftPlayerRequest(
            request.hasMinecraftUuid() ? request.getMinecraftUuid() : null,
            request.hasMinecraftUsername() ? request.getMinecraftUsername() : null
        );
    }

    static PanelStaffListResponse toStaffListResponse(StaffDirectory directory) {
        PanelStaffListResponse.Builder builder = PanelStaffListResponse.newBuilder();
        directory.staff().stream().map(PanelStaffProtoMapper::toStaffResponse).forEach(builder::addStaff);
        directory.grantableRoles().stream()
            .map(role -> GrantableRole.newBuilder().setId(role.getId()).setName(role.getName()).build())
            .forEach(builder::addGrantableRoles);
        return builder.build();
    }

    static gg.modl.proto.modl.v1.StaffResponse toStaffResponse(StaffResponse staff) {
        gg.modl.proto.modl.v1.StaffResponse.Builder builder = gg.modl.proto.modl.v1.StaffResponse.newBuilder();
        setOptionalString(builder::setId, staff.id());
        setOptionalString(builder::setEmail, staff.email());
        setOptionalString(builder::setUsername, staff.username());
        setOptionalString(builder::setRole, staff.role());
        builder.setKind(toStaffMemberKind(staff.kind()));
        setOptionalString(builder::setAssignedMinecraftUuid, staff.assignedMinecraftUuid());
        setOptionalString(builder::setAssignedMinecraftUsername, staff.assignedMinecraftUsername());
        setOptionalEpochMillis(builder::setCreatedAt, staff.createdAt());
        staff.allowedActions().stream().map(PanelStaffProtoMapper::toStaffMemberAction).forEach(builder::addAllowedActions);
        return builder.build();
    }

    private static StaffMemberKind toStaffMemberKind(StaffResponse.Kind kind) {
        return switch (kind) {
            case ACTIVE -> StaffMemberKind.STAFF_MEMBER_KIND_ACTIVE;
            case INVITATION -> StaffMemberKind.STAFF_MEMBER_KIND_INVITATION;
        };
    }

    private static StaffMemberAction toStaffMemberAction(StaffResponse.Action action) {
        return switch (action) {
            case CHANGE_ROLE -> StaffMemberAction.STAFF_MEMBER_ACTION_CHANGE_ROLE;
            case RENAME -> StaffMemberAction.STAFF_MEMBER_ACTION_RENAME;
            case REMOVE -> StaffMemberAction.STAFF_MEMBER_ACTION_REMOVE;
            case ASSIGN_MINECRAFT_PLAYER -> StaffMemberAction.STAFF_MEMBER_ACTION_ASSIGN_MINECRAFT_PLAYER;
            case RESEND_INVITATION -> StaffMemberAction.STAFF_MEMBER_ACTION_RESEND_INVITATION;
            case CANCEL_INVITATION -> StaffMemberAction.STAFF_MEMBER_ACTION_CANCEL_INVITATION;
        };
    }

    static StaffMutationResponse toStaffMutationResponse(String message, @Nullable StaffResponse staff) {
        StaffMutationResponse.Builder builder = StaffMutationResponse.newBuilder().setMessage(message);
        if (staff != null) {
            builder.setStaffMember(toStaffResponse(staff));
        }
        return builder.build();
    }

    static gg.modl.proto.modl.v1.InviteResultResponse toInviteResultResponse(InviteResultResponse result) {
        gg.modl.proto.modl.v1.InviteResultResponse.Builder builder =
            gg.modl.proto.modl.v1.InviteResultResponse.newBuilder();
        setOptionalString(builder::setMessage, result.message());
        if (result.success() != null) {
            builder.addAllSuccess(result.success());
        }
        if (result.failed() != null) {
            result.failed().stream()
                .map(failed -> FailedInvite.newBuilder()
                    .setEmail(nullToEmpty(failed.email()))
                    .setReason(nullToEmpty(failed.reason()))
                    .build())
                .forEach(builder::addFailed);
        }
        if (result.inviteLinks() != null) {
            result.inviteLinks().stream()
                .map(link -> InviteLink.newBuilder()
                    .setEmail(nullToEmpty(link.email()))
                    .setUrl(nullToEmpty(link.url()))
                    .build())
                .forEach(builder::addInviteLinks);
        }
        return builder.build();
    }
}
