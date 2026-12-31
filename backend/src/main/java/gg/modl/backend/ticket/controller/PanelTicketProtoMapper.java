package gg.modl.backend.ticket.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.addAll;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.asMap;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.longValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.setOptionalString;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.stringValue;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.structListToObjects;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.structToMap;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toStruct;
import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.data.AnalysisQuote;
import gg.modl.backend.media.controller.MediaShareProtoMapper;
import gg.modl.backend.ticket.assignment.AssignableStaff;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.dto.request.AddNoteRequest;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.dto.request.BulkTicketUpdateRequest;
import gg.modl.backend.ticket.dto.request.UpdateTicketRequest;
import gg.modl.backend.ticket.dto.response.PaginatedTicketsResponse;
import gg.modl.backend.ticket.dto.response.PlayerTicketResponse;
import gg.modl.backend.ticket.dto.response.TicketListItemResponse;
import gg.modl.backend.ticket.dto.response.TicketMediaView;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import gg.modl.proto.modl.v1.AddTicketReplyResponse;
import gg.modl.proto.modl.v1.AiEvidenceQuote;
import gg.modl.proto.modl.v1.AssignableStaffResponse;
import gg.modl.proto.modl.v1.BulkTicketUpdateResponse;
import gg.modl.proto.modl.v1.ChatEvidenceQuote;
import gg.modl.proto.modl.v1.MarkTicketSubscriptionReadResponse;
import gg.modl.proto.modl.v1.PlayerTicketItem;
import gg.modl.proto.modl.v1.PlayerTicketsResponse;
import gg.modl.proto.modl.v1.SubscriptionUpdatesResponse;
import gg.modl.proto.modl.v1.TicketAssignees;
import gg.modl.proto.modl.v1.TicketChatMessage;
import gg.modl.proto.modl.v1.TicketMedia;
import gg.modl.proto.modl.v1.TicketMediaList;
import gg.modl.proto.modl.v1.TicketTagsResponse;
import gg.modl.proto.modl.v1.TicketsMediaResponse;
import gg.modl.proto.modl.v1.VoiceEvidenceQuote;
import java.util.List;
import java.util.Map;

public final class PanelTicketProtoMapper {
    private PanelTicketProtoMapper() {
    }

    public static gg.modl.proto.modl.v1.TicketResponse toTicketResponse(TicketResponse ticket) {
        gg.modl.proto.modl.v1.TicketResponse.Builder builder = gg.modl.proto.modl.v1.TicketResponse.newBuilder()
            .setId(stringValue(ticket.id()))
            .setType(stringValue(ticket.type()))
            .setCategory(stringValue(ticket.category()))
            .setSubject(stringValue(ticket.subject()))
            .setStatus(stringValue(ticket.status()))
            .setAppealWorkflowStatus(stringValue(ticket.appealWorkflowStatus()))
            .setCreatorName(stringValue(ticket.creatorName()))
            .setCreatorUuid(stringValue(ticket.creatorUuid()))
            .setReportedBy(stringValue(ticket.reportedBy()))
            .setReportedPlayer(stringValue(ticket.reportedPlayer()))
            .setReportedPlayerUuid(stringValue(ticket.reportedPlayerUuid()))
            .setDate(longValue(ticket.date()))
            .setLocked(ticket.locked())
            .setEmailAuthEnabled(ticket.emailAuthEnabled())
            .setHidden(ticket.hidden())
            .setReplayUrl(stringValue(ticket.replayUrl()))
            .setPublicUrl(stringValue(ticket.publicUrl()))
            .setAutomod(ticket.automod())
            .setAutomated(ticket.automated());

        addAll(ticket.messages(), PanelTicketProtoMapper::toTicketReply, builder::addMessages);
        addAll(ticket.notes(), PanelTicketProtoMapper::toTicketNote, builder::addNotes);
        addAll(ticket.tags(), value -> value, builder::addTags);
        addAll(ticket.chatMessages(), PanelTicketProtoMapper::toChatMessage, builder::addChatMessages);
        addAll(ticket.assignedTo(), value -> value, builder::addAssignedTo);
        addAll(ticket.media(), PanelTicketProtoMapper::toTicketMedia, builder::addMedia);

        if (ticket.formData() != null) {
            builder.setFormData(toStruct(ticket.formData()));
        }
        if (ticket.data() != null) {
            builder.setData(toStruct(ticket.data()));
        }
        if (ticket.aiAnalysis() != null) {
            builder.setAiAnalysis(toAiAnalysis(ticket.aiAnalysis()));
        }
        return builder.build();
    }

    static TicketsMediaResponse toTicketsMedia(Map<String, List<TicketMediaView>> byTicket) {
        TicketsMediaResponse.Builder response = TicketsMediaResponse.newBuilder();
        byTicket.forEach((ticketId, media) -> response.putByTicket(ticketId, TicketMediaList.newBuilder()
            .addAllMedia(media.stream().map(PanelTicketProtoMapper::toTicketMedia).toList())
            .build()));
        return response.build();
    }

    private static TicketMedia toTicketMedia(TicketMediaView media) {
        return TicketMedia.newBuilder()
            .setKind(MediaShareProtoMapper.toProto(media.kind()))
            .setId(media.id())
            .setStatus(MediaShareProtoMapper.toProto(media.status()))
            .setTargetName(media.targetName() == null ? "" : media.targetName())
            .setDurationMs(media.durationMs())
            .setTrackCount(media.trackCount())
            .setCapturedAt(toTimestamp(media.capturedAt()))
            .build();
    }

    static gg.modl.proto.modl.v1.PaginatedTicketsResponse toPaginatedTicketsResponse(PaginatedTicketsResponse response) {
        gg.modl.proto.modl.v1.PaginatedTicketsResponse.Builder builder =
            gg.modl.proto.modl.v1.PaginatedTicketsResponse.newBuilder();

        addAll(response.tickets(), PanelTicketProtoMapper::toTicketListItem, builder::addTickets);

        PaginatedTicketsResponse.PaginationInfo pagination = response.pagination();
        if (pagination != null) {
            builder.setPagination(gg.modl.proto.modl.v1.PaginatedTicketsResponse.PaginatedTicketsPaginationInfo.newBuilder()
                .setCurrent(pagination.current())
                .setTotal(pagination.total())
                .setLimit(pagination.limit())
                .setTotalTickets(pagination.totalTickets())
                .setHasNext(pagination.hasNext())
                .setHasPrev(pagination.hasPrev()));
        }

        PaginatedTicketsResponse.FiltersInfo filters = response.filters();
        if (filters != null) {
            gg.modl.proto.modl.v1.PaginatedTicketsResponse.PaginatedTicketsFiltersInfo.Builder filtersBuilder =
                gg.modl.proto.modl.v1.PaginatedTicketsResponse.PaginatedTicketsFiltersInfo.newBuilder()
                    .setSearch(stringValue(filters.search()))
                    .setStatus(stringValue(filters.status()));
            addAll(filters.types(), value -> value, filtersBuilder::addTypes);
            builder.setFilters(filtersBuilder);
        }
        return builder.setOpen(response.open()).setClosed(response.closed()).build();
    }

    static BulkTicketUpdateResponse toBulkTicketUpdateResponse(int updated, String message) {
        return BulkTicketUpdateResponse.newBuilder()
            .setUpdated(updated)
            .setMessage(stringValue(message))
            .build();
    }

    static AddTicketReplyResponse toAddReplyResponse(TicketReply reply) {
        return AddTicketReplyResponse.newBuilder()
            .setSuccess(true)
            .setReply(PublicTicketProtoMapper.toPublicReply(reply))
            .build();
    }

    static TicketTagsResponse toTagsResponse(List<String> tags) {
        TicketTagsResponse.Builder builder =
            TicketTagsResponse.newBuilder();
        addAll(tags, value -> value, builder::addTags);
        return builder.build();
    }

    static AssignableStaffResponse toAssignableStaff(List<AssignableStaff> staff) {
        AssignableStaffResponse.Builder builder = AssignableStaffResponse.newBuilder();
        staff.forEach(member -> builder.addStaffBuilder().setName(member.name()).setMinecraftUuid(stringValue(member.minecraftUuid())));
        return builder.build();
    }

    static TicketAssignees toAssignees(List<String> names) {
        return TicketAssignees.newBuilder().addAllNames(names).build();
    }

    static PlayerTicketsResponse toPlayerTicketsResponse(List<PlayerTicketResponse> tickets) {
        PlayerTicketsResponse.Builder builder =
            PlayerTicketsResponse.newBuilder();
        addAll(tickets, PanelTicketProtoMapper::toPlayerTicketItem, builder::addTickets);
        return builder.build();
    }

    private static PlayerTicketItem toPlayerTicketItem(PlayerTicketResponse ticket) {
        PlayerTicketItem.Builder builder = PlayerTicketItem.newBuilder()
            .setId(ticket.id())
            .setStatus(ticket.status())
            .setType(ticket.type())
            .setLocked(ticket.locked())
            .setCreated(toTimestamp(ticket.created()));
        setOptionalString(builder::setSubject, ticket.subject());
        setOptionalString(builder::setCreatorName, ticket.creatorName());
        setOptionalString(builder::setCreatorUuid, ticket.creatorUuid());
        setOptionalString(builder::setReportedPlayer, ticket.reportedPlayer());
        setOptionalString(builder::setReportedPlayerUuid, ticket.reportedPlayerUuid());
        addAll(ticket.tags(), value -> value, builder::addTags);
        addAll(ticket.assignedTo(), value -> value, builder::addAssignedTo);
        return builder.build();
    }

    static gg.modl.proto.modl.v1.TicketNote toTicketNoteResponse(TicketNote note) {
        return toTicketNote(note);
    }

    static SubscriptionUpdatesResponse toSubscriptionUpdatesResponse(
        List<gg.modl.backend.ticket.dto.response.SubscriptionUpdateResponse> updates
    ) {
        SubscriptionUpdatesResponse.Builder builder =
            SubscriptionUpdatesResponse.newBuilder();
        addAll(updates, PanelTicketProtoMapper::toSubscriptionUpdate, builder::addUpdates);
        return builder.build();
    }

    static MarkTicketSubscriptionReadResponse toMarkTicketReadResponse(String message) {
        return MarkTicketSubscriptionReadResponse.newBuilder()
            .setMessage(stringValue(message))
            .build();
    }

    private static gg.modl.proto.modl.v1.SubscriptionUpdateResponse toSubscriptionUpdate(
        gg.modl.backend.ticket.dto.response.SubscriptionUpdateResponse update
    ) {
        gg.modl.proto.modl.v1.SubscriptionUpdateResponse.Builder builder =
            gg.modl.proto.modl.v1.SubscriptionUpdateResponse.newBuilder()
                .setId(stringValue(update.id()))
                .setTicketId(stringValue(update.ticketId()))
                .setTicketTitle(stringValue(update.ticketTitle()))
                .setReplyContent(stringValue(update.replyContent()))
                .setReplyBy(stringValue(update.replyBy()))
                .setReplyAt(longValue(update.replyAt()))
                .setIsRead(update.isRead());
        if (update.additionalCount() != null) {
            builder.setAdditionalCount(update.additionalCount());
        }
        return builder.build();
    }

    static UpdateTicketRequest fromUpdateTicketRequest(gg.modl.proto.modl.v1.UpdateTicketRequest request,
                                                       String staffName) {
        return new UpdateTicketRequest(
            request.hasStatus() ? request.getStatus() : null,
            request.hasLocked() ? request.getLocked() : null,
            request.hasNewReply() ? fromAddReplyRequest(request.getNewReply(), staffName) : null,
            request.hasNewNote() ? fromAddNoteRequest(request.getNewNote()) : null,
            request.hasData() ? structToMap(request.getData()) : null,
            request.hasHidden() ? request.getHidden() : null,
            request.hasAssignees() ? namesOf(request.getAssignees()) : null,
            staffName
        );
    }

    private static List<String> namesOf(TicketAssignees assignees) {
        return List.copyOf(assignees.getNamesList());
    }

    public static AddReplyRequest fromAddReplyRequest(gg.modl.proto.modl.v1.AddReplyRequest request, String staffName) {
        return new AddReplyRequest(
            staffName,
            request.getContent(),
            structListToObjects(request.getAttachmentsList()),
            request.hasAction() ? request.getAction() : null,
            request.hasId() ? request.getId() : null
        );
    }

    static AddNoteRequest fromAddNoteRequest(gg.modl.proto.modl.v1.AddNoteRequest request) {
        return new AddNoteRequest(
            request.getText(),
            structListToObjects(request.getAttachmentsList())
        );
    }

    static BulkTicketUpdateRequest fromBulkTicketUpdateRequest(gg.modl.proto.modl.v1.BulkTicketUpdateRequest request) {
        return new BulkTicketUpdateRequest(
            List.copyOf(request.getTicketIdsList()),
            request.hasLocked() ? request.getLocked() : null,
            request.getAddLabelsList().isEmpty() ? null : List.copyOf(request.getAddLabelsList()),
            request.getRemoveLabelsList().isEmpty() ? null : List.copyOf(request.getRemoveLabelsList()),
            request.hasAssignees() ? namesOf(request.getAssignees()) : null,
            request.hasHidden() ? request.getHidden() : null
        );
    }

    private static gg.modl.proto.modl.v1.TicketListItemResponse toTicketListItem(TicketListItemResponse item) {
        gg.modl.proto.modl.v1.TicketListItemResponse.Builder builder =
            gg.modl.proto.modl.v1.TicketListItemResponse.newBuilder()
                .setId(stringValue(item.id()))
                .setSubject(stringValue(item.subject()))
                .setStatus(stringValue(item.status()))
                .setReportedBy(stringValue(item.reportedBy()))
                .setReportedByName(stringValue(item.reportedByName()))
                .setDate(longValue(item.date()))
                .setCategory(stringValue(item.category()))
                .setLocked(item.locked())
                .setType(stringValue(item.type()))
                .setReplyCount(item.replyCount())
                .setHidden(item.hidden());

        if (item.lastReply() != null) {
            builder.setLastReply(toTicketReply(item.lastReply()));
        }
        addAll(item.tags(), value -> value, builder::addTags);
        addAll(item.assignedTo(), value -> value, builder::addAssignedTo);
        return builder.build();
    }

    public static gg.modl.proto.modl.v1.TicketReply toTicketReply(TicketReply reply) {
        gg.modl.proto.modl.v1.TicketReply.Builder builder = gg.modl.proto.modl.v1.TicketReply.newBuilder()
            .setId(stringValue(reply.getId()))
            .setName(stringValue(reply.getName()))
            .setAvatar(stringValue(reply.getAvatar()))
            .setContent(stringValue(reply.getContent()))
            .setType(stringValue(reply.getType()))
            .setCreated(longValue(reply.getCreated()))
            .setStaff(reply.isStaff())
            .setAction(stringValue(reply.getAction()));
        addAll(reply.getAttachments(), value -> toStruct(asMap(value)), builder::addAttachments);
        return builder.build();
    }

    private static gg.modl.proto.modl.v1.TicketNote toTicketNote(TicketNote note) {
        gg.modl.proto.modl.v1.TicketNote.Builder builder = gg.modl.proto.modl.v1.TicketNote.newBuilder()
            .setText(stringValue(note.getText()))
            .setIssuerName(stringValue(note.getIssuerName()))
            .setDate(longValue(note.getDate()));
        addAll(note.getAttachments(), value -> toStruct(asMap(value)), builder::addAttachments);
        return builder.build();
    }

    private static TicketChatMessage toChatMessage(Ticket.ChatMessage message) {
        return TicketChatMessage.newBuilder()
            .setContent(stringValue(message.getContent()))
            .setTimestamp(longValue(message.getTimestamp()))
            .setSender(stringValue(message.getSender()))
            .build();
    }

    private static AiEvidenceQuote toEvidenceQuote(AnalysisQuote quote) {
        return switch (quote) {
            case AnalysisQuote.ChatQuote chat -> AiEvidenceQuote.newBuilder()
                .setChat(ChatEvidenceQuote.newBuilder().setLineIndex(chat.lineIndex()).setText(chat.text()))
                .build();
            case AnalysisQuote.VoiceQuote voice -> AiEvidenceQuote.newBuilder()
                .setVoice(VoiceEvidenceQuote.newBuilder()
                    .setClipId(voice.clipId())
                    .setSpeakerUuid(voice.speakerUuid())
                    .setLineKey(voice.lineKey()))
                .build();
        };
    }

    public static gg.modl.proto.modl.v1.AIAnalysisResult toAiAnalysis(AIAnalysisResult analysis) {
        gg.modl.proto.modl.v1.AIAnalysisResult.Builder builder = gg.modl.proto.modl.v1.AIAnalysisResult.newBuilder()
            .setAnalysis(stringValue(analysis.getAnalysis()))
            .setCreatedAt(longValue(analysis.getCreatedAt()))
            .setWasAppliedAutomatically(analysis.isWasAppliedAutomatically())
            .setDismissed(analysis.isDismissed())
            .setUnverified(analysis.isUnverified());
        setOptionalString(builder::setAppliedBy, analysis.getAppliedBy());
        setOptionalString(builder::setPunishmentId, analysis.getPunishmentId());
        analysis.getQuotes().forEach(quote -> builder.addQuotes(toEvidenceQuote(quote)));

        AIAnalysisResult.SuggestedAction action = analysis.getSuggestedAction();
        if (action != null) {
            builder.setSuggestedAction(gg.modl.proto.modl.v1.AIAnalysisResult.SuggestedAction.newBuilder()
                .setPunishmentTypeId(action.getPunishmentTypeId())
                .setSeverity(stringValue(action.getSeverity())));
        }
        return builder.build();
    }
}
