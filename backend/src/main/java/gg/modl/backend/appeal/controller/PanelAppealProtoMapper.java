package gg.modl.backend.appeal.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.addAll;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.structToMap;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.valuesToObjects;

import gg.modl.backend.appeal.dto.request.CreateAppealRequest;
import gg.modl.backend.ticket.controller.PanelTicketProtoMapper;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import gg.modl.proto.modl.v1.AppealTicketsResponse;
import java.util.List;
import java.util.Map;

final class PanelAppealProtoMapper {
    private PanelAppealProtoMapper() {
    }

    static AppealTicketsResponse toAppealTicketsResponse(List<TicketResponse> appeals) {
        AppealTicketsResponse.Builder builder = AppealTicketsResponse.newBuilder();
        addAll(appeals, PanelTicketProtoMapper::toTicketResponse, builder::addTickets);
        return builder.build();
    }

    static CreateAppealRequest fromCreateAppealRequest(
        gg.modl.proto.modl.v1.CreateAppealRequest request
    ) {
        return new CreateAppealRequest(
            request.getPunishmentId(),
            request.getPlayerUuid(),
            request.getEmail(),
            request.hasReason() ? request.getReason() : null,
            request.hasEvidence() ? request.getEvidence() : null,
            request.hasAdditionalData() ? structToMap(request.getAdditionalData()) : null,
            valuesToObjects(request.getAttachmentsList()),
            request.getFieldLabelsMap().isEmpty() ? null : Map.copyOf(request.getFieldLabelsMap())
        );
    }
}
