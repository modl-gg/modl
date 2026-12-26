package gg.modl.backend.player.service;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalLong;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;

import gg.modl.backend.infrastructure.proto.ProtoMapperSupport;
import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.backend.player.dto.response.ActiveStaffMemberView;
import gg.modl.backend.player.dto.response.PlayerNotificationView;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.backend.player.dto.response.Staff2faVerificationView;
import gg.modl.backend.player.dto.response.StaffNoticeView;
import gg.modl.backend.player.dto.response.SyncDataView;
import gg.modl.backend.player.dto.response.SyncInForceView;
import gg.modl.backend.player.dto.response.SyncPunishmentEntry;
import gg.modl.backend.player.dto.response.SyncResult;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.proto.modl.v1.SyncActiveStaffMember;
import gg.modl.proto.modl.v1.SyncData;
import gg.modl.proto.modl.v1.SyncInForce;
import gg.modl.proto.modl.v1.SyncModifiedPunishment;
import gg.modl.proto.modl.v1.SyncMuteChannels;
import gg.modl.proto.modl.v1.SyncPendingPunishment;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import gg.modl.proto.modl.v1.SyncPunishmentModification;
import gg.modl.proto.modl.v1.SyncPunishmentOutcome;
import gg.modl.proto.modl.v1.SyncPunishmentWithModifications;
import gg.modl.proto.modl.v1.SyncResponse;
import gg.modl.proto.modl.v1.SyncStaff2faVerification;
import gg.modl.proto.modl.v1.SyncStaffNotification;
import org.springframework.stereotype.Component;

@Component
public class SyncProtoFactory {

    public SyncResponse toSyncResponse(SyncResult body) {
        return SyncResponse.newBuilder()
            .setTimestamp(stringValue(body.timestamp()))
            .setData(toSyncData(body.data()))
            .build();
    }

    public SyncData toSyncData(SyncDataView data) {
        SyncData.Builder builder = SyncData.newBuilder();

        data.pendingPunishments().stream()
            .map(this::toPendingPunishment)
            .forEach(builder::addPendingPunishments);
        data.recentlyModifiedPunishments().stream()
            .map(this::toModifiedPunishment)
            .forEach(builder::addRecentlyModifiedPunishments);
        data.playerNotifications().stream()
            .map(this::toPlayerNotification)
            .forEach(builder::addPlayerNotifications);
        data.activeStaffMembers().stream()
            .map(this::toActiveStaffMember)
            .forEach(builder::addActiveStaffMembers);
        data.staffNotifications().stream()
            .map(this::toStaffNotification)
            .forEach(builder::addStaffNotifications);
        if (data.staff2faVerifications() != null) {
            data.staff2faVerifications().stream()
                .map(this::toStaff2faVerification)
                .forEach(builder::addStaff2FaVerifications);
        }

        setOptionalLong(builder::setStaffPermissionsUpdatedAt, data.staffPermissionsUpdatedAt());
        setOptionalLong(builder::setPunishmentTypesUpdatedAt, data.punishmentTypesUpdatedAt());
        if (data.panelUrl() != null) {
            builder.setPanelUrl(data.panelUrl());
        }
        data.inForce().stream()
            .map(this::toInForce)
            .forEach(builder::addInForce);
        return builder.build();
    }

    private SyncInForce toInForce(SyncInForceView entry) {
        SyncInForce.Builder inForce = SyncInForce.newBuilder()
            .setMinecraftUuid(stringValue(entry.minecraftUuid()))
            .setUsername(stringValue(entry.username()));
        if (entry.ban() != null) {
            inForce.setBan(SimplePunishmentProto.of(entry.ban()));
        }
        entry.mutes().forEach(mute -> inForce.addMutes(SimplePunishmentProto.of(mute)));
        return inForce.build();
    }

    public SyncMuteChannels toMuteChannels(PunishmentRecord changed, MuteChannels channels) {
        return SyncMuteChannels.newBuilder()
            .setMinecraftUuid(stringValue(changed.playerMinecraftUuid()))
            .setPunishmentId(stringValue(changed.punishment().getId()))
            .setMutesChat(channels.chat())
            .setMutesVoice(channels.voice())
            .build();
    }

    public SyncPendingPunishment toPendingPunishment(SyncPunishmentEntry entry) {
        return SyncPendingPunishment.newBuilder()
            .setMinecraftUuid(stringValue(entry.minecraftUuid()))
            .setUsername(stringValue(entry.username()))
            .setPunishment(SimplePunishmentProto.of(entry.punishment()))
            .build();
    }

    public SyncModifiedPunishment toModifiedPunishment(SyncPunishmentEntry entry) {
        return SyncModifiedPunishment.newBuilder()
            .setMinecraftUuid(stringValue(entry.minecraftUuid()))
            .setUsername(stringValue(entry.username()))
            .setPunishment(toPunishmentWithModifications(entry.punishment()))
            .build();
    }

    public SyncPlayerNotification toPlayerNotification(PlayerNotificationView notification) {
        return PlayerNotificationProto.of(notification);
    }

    public SyncStaffNotification toStaffNotification(StaffNoticeView notice) {
        SyncStaffNotification.Builder builder = SyncStaffNotification.newBuilder()
            .setId(notice.id())
            .setType(notice.type().name())
            .setMessage(notice.message())
            .setTimestamp(notice.timestamp());
        if (notice.data() != null) {
            builder.setData(ProtoMapperSupport.legacyStruct(notice.data()));
        }
        return builder.build();
    }

    public SyncActiveStaffMember toActiveStaffMember(ActiveStaffMemberView staff) {
        return SyncActiveStaffMember.newBuilder()
            .setMinecraftUuid(staff.minecraftUuid())
            .setMinecraftUsername(staff.minecraftUsername())
            .setStaffUsername(staff.staffUsername())
            .setStaffRole(staff.staffRole())
            .setSuperAdmin(staff.superAdmin())
            .setStaffId(staff.staffId())
            .addAllPermissions(staff.permissions())
            .setTwoFactorSessionValid(staff.twoFactorSessionValid())
            .build();
    }

    public SyncStaff2faVerification toStaff2faVerification(Staff2faVerificationView verification) {
        return SyncStaff2faVerification.newBuilder()
            .setMinecraftUuid(verification.minecraftUuid())
            .setIp(verification.ip())
            .build();
    }

    private SyncPunishmentWithModifications toPunishmentWithModifications(SimplePunishmentView punishment) {
        SyncPunishmentWithModifications.Builder builder = SyncPunishmentWithModifications.newBuilder()
            .setId(stringValue(punishment.id()))
            .setOutcome(toOutcome(punishment));
        punishment.modifications().stream()
            .map(this::toPunishmentModification)
            .forEach(builder::addModifications);
        return builder.build();
    }

    private static SyncPunishmentOutcome toOutcome(SimplePunishmentView punishment) {
        SyncPunishmentOutcome.Builder outcome = SyncPunishmentOutcome.newBuilder().setEnded(punishment.ended());
        setOptionalLong(outcome::setExpiration, punishment.expiration());
        return outcome.build();
    }

    private SyncPunishmentModification toPunishmentModification(SimplePunishmentView.Modification modification) {
        SyncPunishmentModification.Builder builder = SyncPunishmentModification.newBuilder()
            .setType(stringValue(modification.type()));

        setOptionalLong(builder::setTimestamp, modification.timestamp());
        setOptionalLong(builder::setEffectiveDuration, modification.effectiveDuration());
        return builder.build();
    }
}
