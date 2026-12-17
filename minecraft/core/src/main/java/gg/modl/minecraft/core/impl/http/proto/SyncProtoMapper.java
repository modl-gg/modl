package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.http.request.SyncRequest;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.proto.modl.v1.SyncActiveStaffMember;
import gg.modl.proto.modl.v1.SyncChatLogEntry;
import gg.modl.proto.modl.v1.SyncCommandLogEntry;
import gg.modl.proto.modl.v1.SyncData;
import gg.modl.proto.modl.v1.SyncInForce;
import gg.modl.proto.modl.v1.SyncModifiedPunishment;
import gg.modl.proto.modl.v1.SyncOnlinePlayer;
import gg.modl.proto.modl.v1.SyncPendingPunishment;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import gg.modl.proto.modl.v1.SyncPunishmentModification;
import gg.modl.proto.modl.v1.SyncPunishmentWithModifications;
import gg.modl.proto.modl.v1.SyncStaff2faVerification;
import gg.modl.proto.modl.v1.SyncStaffNotification;

import java.util.ArrayList;
import java.util.List;

public final class SyncProtoMapper {

    private SyncProtoMapper() {
    }

    public static gg.modl.proto.modl.v1.SyncRequest toProto(SyncRequest request) {
        gg.modl.proto.modl.v1.SyncRequest.Builder builder = gg.modl.proto.modl.v1.SyncRequest.newBuilder()
            .setLastSyncTimestamp(request.getLastSyncTimestamp());

        if (request.getServerName() != null) builder.setServerName(request.getServerName());
        if (request.getServerInstanceId() != null) builder.setServerInstanceId(request.getServerInstanceId());

        if (request.getOnlinePlayers() != null) {
            request.getOnlinePlayers().forEach(player -> builder.addOnlinePlayers(toProto(player)));
        }

        if (request.getChatLogs() != null) {
            request.getChatLogs().forEach(log -> builder.addChatLogs(SyncChatLogEntry.newBuilder()
                .setUuid(ProtoConversions.nullToEmpty(log.getUuid()))
                .setUsername(ProtoConversions.nullToEmpty(log.getUsername()))
                .setMessage(ProtoConversions.nullToEmpty(log.getMessage()))
                .setServer(ProtoConversions.nullToEmpty(log.getServer()))
                .setTimestamp(log.getTimestamp())
                .build()));
        }

        if (request.getCommandLogs() != null) {
            request.getCommandLogs().forEach(log -> builder.addCommandLogs(SyncCommandLogEntry.newBuilder()
                .setUuid(ProtoConversions.nullToEmpty(log.getUuid()))
                .setUsername(ProtoConversions.nullToEmpty(log.getUsername()))
                .setCommand(ProtoConversions.nullToEmpty(log.getCommand()))
                .setServer(ProtoConversions.nullToEmpty(log.getServer()))
                .setTimestamp(log.getTimestamp())
                .build()));
        }

        return builder.build();
    }

    private static SyncOnlinePlayer toProto(SyncRequest.OnlinePlayer player) {
        SyncOnlinePlayer.Builder builder = SyncOnlinePlayer.newBuilder()
            .setUuid(player.getUuid())
            .setUsername(player.getUsername())
            .setSessionDurationMs(player.getSessionDurationMs());
        if (player.getIpAddress() != null) builder.setIpAddress(player.getIpAddress());
        return builder.build();
    }

    public static SyncResponse toSyncResponse(gg.modl.proto.modl.v1.SyncResponse proto) {
        return new SyncResponse(proto.getTimestamp(), toSyncData(proto.getData()));
    }

    private static SyncResponse.SyncData toSyncData(SyncData proto) {
        List<SyncResponse.PendingPunishment> pending = new ArrayList<>();
        proto.getPendingPunishmentsList().forEach(p -> pending.add(toPendingPunishment(p)));

        List<SyncResponse.PendingPunishment> recentlyStarted = new ArrayList<>();
        proto.getRecentlyStartedPunishmentsList().forEach(p -> recentlyStarted.add(toPendingPunishment(p)));

        List<SyncResponse.ModifiedPunishment> recentlyModified = new ArrayList<>();
        proto.getRecentlyModifiedPunishmentsList().forEach(p -> recentlyModified.add(toModifiedPunishment(p)));

        List<SyncResponse.PlayerNotification> playerNotifications = new ArrayList<>();
        proto.getPlayerNotificationsList().forEach(n -> playerNotifications.add(toPlayerNotification(n)));

        List<SyncResponse.ActiveStaffMember> activeStaff = new ArrayList<>();
        proto.getActiveStaffMembersList().forEach(s -> activeStaff.add(toActiveStaffMember(s)));

        List<SyncResponse.StaffNotification> staffNotifications = new ArrayList<>();
        proto.getStaffNotificationsList().forEach(n -> staffNotifications.add(toStaffNotification(n)));

        List<SyncResponse.Staff2faVerification> verifications = new ArrayList<>();
        proto.getStaff2FaVerificationsList().forEach(v -> verifications.add(toStaff2faVerification(v)));

        return SyncResponse.SyncData.builder()
            .pendingPunishments(pending)
            .recentlyStartedPunishments(recentlyStarted)
            .recentlyModifiedPunishments(recentlyModified)
            .playerNotifications(playerNotifications)
            .activeStaffMembers(activeStaff)
            .staffNotifications(staffNotifications)
            .staff2faVerifications(verifications)
            .staffPermissionsUpdatedAt(proto.hasStaffPermissionsUpdatedAt() ? proto.getStaffPermissionsUpdatedAt() : null)
            .punishmentTypesUpdatedAt(proto.hasPunishmentTypesUpdatedAt() ? proto.getPunishmentTypesUpdatedAt() : null)
            .panelUrl(proto.hasPanelUrl() ? proto.getPanelUrl() : null)
            .inForce(toInForce(proto.getInForceList()))
            .build();
    }

    private static List<SyncResponse.InForce> toInForce(List<SyncInForce> protos) {
        List<SyncResponse.InForce> inForce = new ArrayList<>(protos.size());
        for (SyncInForce proto : protos) {
            inForce.add(new SyncResponse.InForce(proto.getMinecraftUuid(), proto.getUsername(),
                proto.hasBan() ? PlayerProtoMapper.toSimplePunishment(proto.getBan()) : null,
                proto.hasMute() ? PlayerProtoMapper.toSimplePunishment(proto.getMute()) : null));
        }
        return inForce;
    }

    private static SyncResponse.PendingPunishment toPendingPunishment(SyncPendingPunishment proto) {
        return new SyncResponse.PendingPunishment(
            proto.getMinecraftUuid(),
            proto.getUsername(),
            PlayerProtoMapper.toSimplePunishment(proto.getPunishment()));
    }

    private static SyncResponse.ModifiedPunishment toModifiedPunishment(SyncModifiedPunishment proto) {
        return new SyncResponse.ModifiedPunishment(
            proto.getMinecraftUuid(),
            proto.getUsername(),
            toPunishmentWithModifications(proto.getPunishment()));
    }

    private static SyncResponse.PunishmentWithModifications toPunishmentWithModifications(
        SyncPunishmentWithModifications proto) {
        List<SyncResponse.PunishmentModification> modifications = new ArrayList<>();
        proto.getModificationsList().forEach(m -> modifications.add(toPunishmentModification(m)));
        return new SyncResponse.PunishmentWithModifications(proto.getId(), modifications);
    }

    private static SyncResponse.PunishmentModification toPunishmentModification(SyncPunishmentModification proto) {
        return new SyncResponse.PunishmentModification(
            proto.getType(),
            proto.hasTimestamp() ? proto.getTimestamp() : null,
            proto.hasEffectiveDuration() ? proto.getEffectiveDuration() : null);
    }

    private static SyncResponse.PlayerNotification toPlayerNotification(SyncPlayerNotification proto) {
        return new SyncResponse.PlayerNotification(
            proto.getId(),
            proto.getMessage(),
            proto.getType(),
            proto.hasTargetPlayerUuid() ? proto.getTargetPlayerUuid() : null,
            proto.hasData() ? ProtoConversions.structToMap(proto.getData()) : null,
            proto.hasTimestamp() ? proto.getTimestamp() : null);
    }

    private static SyncResponse.ActiveStaffMember toActiveStaffMember(SyncActiveStaffMember proto) {
        return new SyncResponse.ActiveStaffMember(
            proto.getMinecraftUuid(),
            proto.getMinecraftUsername(),
            proto.getStaffUsername(),
            proto.getStaffRole(),
            proto.getStaffId(),
            new ArrayList<>(proto.getPermissionsList()),
            proto.hasTwoFactorSessionValid() ? proto.getTwoFactorSessionValid() : null);
    }

    private static SyncResponse.StaffNotification toStaffNotification(SyncStaffNotification proto) {
        return new SyncResponse.StaffNotification(
            proto.getId(),
            proto.getType(),
            proto.getMessage(),
            proto.hasData() ? ProtoConversions.structToMap(proto.getData()) : null,
            proto.hasTimestamp() ? proto.getTimestamp() : null);
    }

    private static SyncResponse.Staff2faVerification toStaff2faVerification(SyncStaff2faVerification proto) {
        return new SyncResponse.Staff2faVerification(proto.getMinecraftUuid(),
            proto.hasIp() ? proto.getIp() : null);
    }
}
