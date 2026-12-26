package gg.modl.minecraft.core.impl.http.proto;

import gg.modl.minecraft.api.MediaKind;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.ClaimTicketRequest;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.response.ClaimTicketResponse;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.api.http.response.TicketsResponse;
import gg.modl.proto.modl.v1.AttachTicketEvidenceRequest;
import gg.modl.proto.modl.v1.MinecraftTicketListItem;
import gg.modl.proto.modl.v1.TicketMediaRef;

import java.util.ArrayList;
import java.util.List;

public final class TicketProtoMapper {

    private TicketProtoMapper() {
    }

    public static gg.modl.proto.modl.v1.MinecraftCreateTicketRequest toProto(CreateTicketRequest request) {
        gg.modl.proto.modl.v1.MinecraftCreateTicketRequest.Builder builder =
            gg.modl.proto.modl.v1.MinecraftCreateTicketRequest.newBuilder()
                .setType(request.getType());

        if (request.getCreatorUuid() != null) builder.setCreatorUuid(request.getCreatorUuid());
        if (request.getAutomatedSource() != null) builder.setAutomatedSource(request.getAutomatedSource());
        if (request.getCreatorName() != null) builder.setCreatorName(request.getCreatorName());
        if (request.getSubject() != null) builder.setSubject(request.getSubject());
        if (request.getDescription() != null) builder.setDescription(request.getDescription());
        if (request.getReportedPlayerUuid() != null) builder.setReportedPlayerUuid(request.getReportedPlayerUuid());
        if (request.getReportedPlayerName() != null) builder.setReportedPlayerName(request.getReportedPlayerName());
        if (request.getPriority() != null) builder.setPriority(request.getPriority());
        if (request.getCreatedServer() != null) builder.setCreatedServer(request.getCreatedServer());
        if (request.getReplayUrl() != null) builder.setReplayUrl(request.getReplayUrl());
        builder.addAllVoiceClipIds(request.getVoiceClipIds());
        if (request.getChatMessages() != null) builder.addAllChatMessages(request.getChatMessages());
        if (request.getTags() != null) builder.addAllTags(request.getTags());
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.MinecraftClaimTicketRequest toProto(ClaimTicketRequest request) {
        gg.modl.proto.modl.v1.MinecraftClaimTicketRequest.Builder builder =
            gg.modl.proto.modl.v1.MinecraftClaimTicketRequest.newBuilder();
        if (request.getPlayerUuid() != null) builder.setPlayerUuid(request.getPlayerUuid());
        if (request.getPlayerName() != null) builder.setPlayerName(request.getPlayerName());
        if (request.getAccessKey() != null) builder.setAccessKey(request.getAccessKey());
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.MinecraftTicketsByIdsRequest toTicketsByIdsRequest(List<String> ticketIds) {
        return gg.modl.proto.modl.v1.MinecraftTicketsByIdsRequest.newBuilder()
            .addAllIds(ticketIds)
            .build();
    }

    public static gg.modl.proto.modl.v1.DismissReportRequest toDismissReportRequest(String dismissedBy, String reason,
                                                                                    ActionIssuer issuer) {
        gg.modl.proto.modl.v1.DismissReportRequest.Builder builder =
            gg.modl.proto.modl.v1.DismissReportRequest.newBuilder();
        if (dismissedBy != null) builder.setDismissedBy(dismissedBy);
        if (reason != null) builder.setReason(reason);
        issuer.writeTo(builder::setIssuerId, builder::setConsole);
        return builder.build();
    }

    public static AttachTicketEvidenceRequest toAttachEvidenceRequest(MediaKind kind, List<String> mediaIds) {
        gg.modl.proto.modl.v1.MediaKind wireKind = kind == MediaKind.REPLAY
            ? gg.modl.proto.modl.v1.MediaKind.MEDIA_KIND_REPLAY
            : gg.modl.proto.modl.v1.MediaKind.MEDIA_KIND_VOICE;
        AttachTicketEvidenceRequest.Builder builder = AttachTicketEvidenceRequest.newBuilder();
        for (String mediaId : mediaIds) builder.addMedia(TicketMediaRef.newBuilder().setKind(wireKind).setId(mediaId));
        return builder.build();
    }

    public static CreateTicketResponse toCreateTicketResponse(gg.modl.proto.modl.v1.MinecraftCreateTicketResponse proto) {
        return new CreateTicketResponse(ProtoConversions.emptyToNull(proto.getTicketId()),
            proto.getMessage(), proto.getSuccess(), proto.hasPublicUrl() ? proto.getPublicUrl() : null);
    }

    public static ClaimTicketResponse toClaimTicketResponse(gg.modl.proto.modl.v1.ClaimTicketResponse proto) {
        return new ClaimTicketResponse(
            proto.getMessage(),
            ProtoConversions.emptyToNull(proto.getTicketId()),
            ProtoConversions.emptyToNull(proto.getSubject()),
            proto.getStatus(),
            proto.getSuccess(),
            proto.hasPublicUrl() ? proto.getPublicUrl() : null);
    }

    public static TicketsResponse toTicketsResponse(gg.modl.proto.modl.v1.TicketsResponse proto) {
        List<TicketsResponse.Ticket> tickets = new ArrayList<>();
        proto.getTicketsList().forEach(t -> tickets.add(toTicket(t)));
        return new TicketsResponse(tickets, proto.getStatus());
    }

    private static TicketsResponse.Ticket toTicket(MinecraftTicketListItem proto) {
        return TicketsResponse.Ticket.builder()
            .id(proto.getId())
            .type(proto.getType())
            .category(ProtoConversions.emptyToNull(proto.getCategory()))
            .subject(ProtoConversions.emptyToNull(proto.getSubject()))
            .status(proto.getStatus())
            .playerName(ProtoConversions.emptyToNull(proto.getPlayerName()))
            .playerUuid(ProtoConversions.emptyToNull(proto.getPlayerUuid()))
            .priority(proto.getPriority())
            .firstReplyContent(proto.hasFirstReplyContent() ? proto.getFirstReplyContent() : null)
            .createdAt(ProtoConversions.instantFromMillis(proto.getCreatedAt()))
            .updatedAt(proto.hasUpdatedAt() ? ProtoConversions.instantFromMillis(proto.getUpdatedAt()) : null)
            .hasStaffResponse(proto.getHasStaffResponse())
            .locked(proto.getLocked())
            .replyCount(proto.getReplyCount())
            .build();
    }
}
