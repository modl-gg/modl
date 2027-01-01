package gg.modl.backend.appeal.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.addAll;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.structToMap;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.valuesToObjects;

import gg.modl.backend.appeal.data.AppealCodeOffer;
import gg.modl.backend.appeal.dto.request.CreateAppealRequest;
import gg.modl.backend.infrastructure.proto.PublicDataRedactor;
import gg.modl.backend.ticket.controller.PanelTicketProtoMapper;
import gg.modl.backend.ticket.controller.PublicTicketProtoMapper;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.dto.response.OpenedTicket;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import gg.modl.proto.modl.v1.AddPublicAppealReplyResponse;
import gg.modl.proto.modl.v1.CreatePublicAppealResponse;
import gg.modl.proto.modl.v1.PublicAppealResponse;
import gg.modl.proto.modl.v1.RequestAppealCodeResponse;
import java.time.temporal.ChronoUnit;
import java.util.Map;

final class PublicAppealProtoMapper {
    private PublicAppealProtoMapper() {
    }

    static PublicAppealResponse toPublicAppealResponse(TicketResponse appeal) {
        PublicAppealResponse.Builder builder = PublicAppealResponse.newBuilder()
            .setId(stringValue(appeal.id()))
            .setType(stringValue(appeal.type()))
            .setSubject(stringValue(appeal.subject()))
            .setStatus(stringValue(appeal.status()))
            .setAppealWorkflowStatus(stringValue(appeal.appealWorkflowStatus()))
            .setCreatorName(stringValue(appeal.creatorName()))
            .setCreatorLinked(appeal.creatorLinked())
            .setLocked(appeal.locked())
            .setData(PublicDataRedactor.toPublicStruct(appeal.data(), PublicDataRedactor.SYSTEM_DATA_ALLOWLIST));

        if (appeal.date() != null) {
            builder.setCreated(toTimestamp(appeal.date()));
        }
        addAll(appeal.messages(), PanelTicketProtoMapper::toTicketReply, builder::addMessages);
        return builder.build();
    }

    static CreateAppealRequest fromCreateAppealRequest(gg.modl.proto.modl.v1.CreateAppealRequest request) {
        return new CreateAppealRequest(
            request.getPunishmentId(),
            request.getPlayerUuid(),
            request.getEmail(),
            request.hasReason() ? request.getReason() : null,
            request.hasEvidence() ? request.getEvidence() : null,
            request.hasAdditionalData() ? structToMap(request.getAdditionalData()) : null,
            valuesToObjects(request.getAttachmentsList())
        );
    }

    static RequestAppealCodeResponse toCodeResponse(AppealCodeOffer offer) {
        return RequestAppealCodeResponse.newBuilder()
            .setValidForSeconds(offer.validFor().toSeconds())
            .setShownInChat(offer.shownInChat())
            .setRejoinNeeded(offer.rejoinNeeded())
            .build();
    }

    static CreatePublicAppealResponse toCreateAppealResponse(OpenedTicket opened) {
        TicketResponse appeal = opened.ticket();
        String workflowStatus = appeal.appealWorkflowStatus() != null
            ? appeal.appealWorkflowStatus()
            : appeal.status();
        String created = appeal.date() != null ? appeal.date().truncatedTo(ChronoUnit.MILLIS).toString() : "";

        return CreatePublicAppealResponse.newBuilder()
            .setSuccess(true)
            .setAppealId(stringValue(appeal.id()))
            .setMessage("Appeal created successfully")
            .setAppeal(CreatePublicAppealResponse.CreatePublicAppealInfo.newBuilder()
                .setId(stringValue(appeal.id()))
                .setIdAlias(stringValue(appeal.id()))
                .setType(stringValue(appeal.type()))
                .setSubject(stringValue(appeal.subject()))
                .setStatus(stringValue(workflowStatus))
                .setAppealWorkflowStatus(stringValue(workflowStatus))
                .setCreated(created))
            .setPublicUrl(stringValue(opened.publicUrl()))
            .build();
    }

    static AddPublicAppealReplyResponse toAddReplyResponse(TicketReply reply) {
        return AddPublicAppealReplyResponse.newBuilder()
            .setSuccess(true)
            .setMessage("Reply added successfully")
            .setReply(PublicTicketProtoMapper.toPublicReply(reply))
            .build();
    }
}
