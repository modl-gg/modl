package gg.modl.backend.ticket.repository;

import static gg.modl.backend.database.jooq.Tables.TICKETS;
import static gg.modl.backend.database.jooq.Tables.TICKET_NOTES;
import static gg.modl.backend.database.jooq.Tables.TICKET_REPLIES;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.ai.data.StoredAnalysis;
import gg.modl.backend.database.JsonColumns;
import gg.modl.backend.database.jooq.tables.records.TicketNotesRecord;
import gg.modl.backend.database.jooq.tables.records.TicketRepliesRecord;
import gg.modl.backend.database.jooq.tables.records.TicketsRecord;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.staff.data.StaffNameKey;
import gg.modl.backend.ticket.data.AppealSubject;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketPriority;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jooq.Field;
import org.jooq.TableField;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.type.TypeReference;

final class TicketRows {
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };
    private static final TypeReference<List<Object>> ATTACHMENTS = new TypeReference<>() {
    };
    private static final TypeReference<List<Ticket.ChatMessage>> CHAT_MESSAGES = new TypeReference<>() {
    };

    private final JsonColumns json;

    TicketRows(JsonColumns json) {
        this.json = json;
    }

    TicketsRecord header(Ticket ticket) {
        TicketsRecord row = new TicketsRecord();
        row.setId(TextLimits.require(TICKETS.ID, ticket.getId()));
        row.setType(TextLimits.require(TICKETS.TYPE, ticket.getType().getId()));
        row.setSubject(ticket.getSubject());
        row.setStatus(TextLimits.require(TICKETS.STATUS, ticket.getStatus().getId()));
        row.setPriority(TextLimits.require(TICKETS.PRIORITY, ticket.getPriority().getId()));
        row.setCreatorUuid(
            TextLimits.requireIfPresent(TICKETS.CREATOR_UUID, UuidUtils.normalizeIfPresent(ticket.getCreatorUuid())));
        row.setCreatorName(TextLimits.requireIfPresent(TICKETS.CREATOR_NAME, ticket.getCreatorName()));
        row.setCreatorAvatar(ticket.getCreatorAvatar());
        row.setReportedPlayerName(TextLimits.requireIfPresent(TICKETS.REPORTED_PLAYER_NAME, ticket.getReportedPlayer()));
        row.setReportedPlayerUuid(TextLimits.requireIfPresent(
            TICKETS.REPORTED_PLAYER_UUID, UuidUtils.normalizeIfPresent(ticket.getReportedPlayerUuid())));
        row.setIsLocked(ticket.isLocked());
        row.setIsHidden(ticket.isHidden());
        row.setEmailAuthEnabled(ticket.isEmailAuthEnabled());
        row.setAppealWorkflowStatus(
            TextLimits.requireIfPresent(TICKETS.APPEAL_WORKFLOW_STATUS, idOf(ticket.getAppealWorkflowStatus())));
        row.setAppealPunishmentId(appealPunishmentId(ticket.getData()));
        row.setPublicAccessKey(TextLimits.require(TICKETS.PUBLIC_ACCESS_KEY, ticket.getPublicAccessKey()));
        row.setFormDataJson(json.writeIfPresent(ticket.getFormData()));
        row.setDataJson(json.writeIfPresent(ticket.getData()));
        row.setChatMessagesJson(json.writeIfPresent(ticket.getChatMessages()));
        row.setAiAnalysisJson(analysisJson(ticket.getAiAnalysis()));
        row.setReplyCount(ticket.getReplies().size());
        Instant updatedAt = ticket.getUpdatedAt() == null ? ticket.getCreated() : ticket.getUpdatedAt();
        row.setCreatedAt(ticket.getCreated());
        row.setUpdatedAt(updatedAt);
        row.setClosedAt(ticket.getStatus().isTerminal() ? updatedAt : null);
        row.setVersion(0);
        return row;
    }

    TicketRepliesRecord reply(String ticketId, TicketReply reply, Instant now) {
        TicketRepliesRecord row = new TicketRepliesRecord();
        row.setTicketId(TextLimits.require(TICKET_REPLIES.TICKET_ID, ticketId));
        row.setId(TextLimits.require(TICKET_REPLIES.ID, reply.getId()));
        String authorName = reply.getName();
        if (authorName != null) {
            row.setAuthorName(TextLimits.require(TICKET_REPLIES.AUTHOR_NAME, authorName));
            row.setAuthorNameLower(TextLimits.require(TICKET_REPLIES.AUTHOR_NAME_LOWER, StaffNameKey.of(authorName)));
        }
        row.setAuthorId(TextLimits.requireIfPresent(TICKET_REPLIES.AUTHOR_ID, reply.getAuthorId()));
        row.setAvatar(reply.getAvatar());
        row.setContent(reply.getContent());
        row.setType(TextLimits.requireIfPresent(TICKET_REPLIES.TYPE, reply.getType()));
        row.setIsStaff(reply.isStaff());
        row.setAction(TextLimits.requireIfPresent(TICKET_REPLIES.ACTION, reply.getAction()));
        row.setAttachmentsJson(attachmentsJson(reply.getAttachments()));
        row.setCreatorIdentifier(
            TextLimits.requireIfPresent(TICKET_REPLIES.CREATOR_IDENTIFIER, reply.getCreatorIdentifier()));
        row.setCreatedAt(reply.getCreated() == null ? now : reply.getCreated());
        return row;
    }

    TicketNotesRecord note(String ticketId, TicketNote note, Instant now) {
        TicketNotesRecord row = new TicketNotesRecord();
        row.setTicketId(TextLimits.require(TICKET_NOTES.TICKET_ID, ticketId));
        row.setBody(note.getText());
        row.setIssuerName(TextLimits.requireIfPresent(TICKET_NOTES.ISSUER_NAME, note.getIssuerName()));
        row.setIssuerId(TextLimits.requireIfPresent(TICKET_NOTES.ISSUER_ID, note.getIssuerId()));
        row.setIssuerAvatar(note.getIssuerAvatar());
        row.setAttachmentsJson(attachmentsJson(note.getAttachments()));
        row.setCreatedAt(note.getDate() == null ? now : note.getDate());
        return row;
    }

    Map<Field<?>, Object> changes(TicketHeaderPatch patch) {
        Map<Field<?>, Object> changes = new LinkedHashMap<>();
        changes.put(TICKETS.UPDATED_AT, patch.updatedAt());
        putIfPresent(changes, TICKETS.CREATED_AT, patch.createdAt());
        TicketStatus status = patch.status();
        if (status != null) {
            changes.put(TICKETS.STATUS, TextLimits.require(TICKETS.STATUS, status.getId()));
            changes.put(TICKETS.CLOSED_AT, closedAt(status, patch.updatedAt()));
        }
        putIfPresent(changes, TICKETS.IS_LOCKED, patch.locked());
        putIfPresent(changes, TICKETS.IS_HIDDEN, patch.hidden());
        putIfPresent(changes, TICKETS.EMAIL_AUTH_ENABLED, patch.emailAuthEnabled());
        putIfPresent(changes, TICKETS.SUBJECT, patch.subject());
        putIfPresent(changes, TICKETS.CREATOR_NAME, TextLimits.requireIfPresent(TICKETS.CREATOR_NAME, patch.creatorName()));
        putIfPresent(changes, TICKETS.CREATOR_UUID,
            TextLimits.requireIfPresent(TICKETS.CREATOR_UUID, UuidUtils.normalizeIfPresent(patch.creatorUuid())));
        putIfPresent(changes, TICKETS.APPEAL_WORKFLOW_STATUS,
            TextLimits.requireIfPresent(TICKETS.APPEAL_WORKFLOW_STATUS, idOf(patch.appealWorkflowStatus())));
        putIfPresent(changes, TICKETS.FORM_DATA_JSON, json.writeIfPresent(patch.formData()));
        Map<String, Object> data = patch.data();
        if (data != null) {
            changes.put(TICKETS.DATA_JSON, json.write(data));
            changes.put(TICKETS.APPEAL_PUNISHMENT_ID, appealPunishmentId(data));
        }
        putIfPresent(changes, TICKETS.AI_ANALYSIS_JSON, analysisJson(patch.aiAnalysis()));
        return changes;
    }

    Ticket ticket(TicketsRecord row, List<String> tags, List<String> assignees, List<TicketRepliesRecord> replies,
                  List<TicketNotesRecord> notes, StaffNames staffNames) {
        return Ticket.builder()
            .id(row.getId())
            .type(TicketCategory.fromStored(row.getType()))
            .subject(row.getSubject())
            .status(TicketStatus.fromStored(row.getStatus()))
            .priority(TicketPriority.fromStored(row.getPriority()))
            .creatorUuid(row.getCreatorUuid())
            .creatorName(row.getCreatorName())
            .creatorAvatar(row.getCreatorAvatar())
            .reportedPlayer(row.getReportedPlayerName())
            .reportedPlayerUuid(row.getReportedPlayerUuid())
            .locked(row.getIsLocked())
            .hidden(row.getIsHidden())
            .emailAuthEnabled(row.getEmailAuthEnabled())
            .appealWorkflowStatus(workflowStatus(row.getAppealWorkflowStatus()))
            .publicAccessKey(row.getPublicAccessKey())
            .formData(json.read(row.getFormDataJson(), MAP))
            .data(json.read(row.getDataJson(), MAP))
            .chatMessages(json.read(row.getChatMessagesJson(), CHAT_MESSAGES))
            .aiAnalysis(analysis(row.getAiAnalysisJson()))
            .tags(new ArrayList<>(tags))
            .assignedTo(new ArrayList<>(assignees))
            .replies(new ArrayList<>(replies.stream().map(reply -> reply(reply, staffNames)).toList()))
            .notes(new ArrayList<>(notes.stream().map(note -> note(note, staffNames)).toList()))
            .created(row.getCreatedAt())
            .updatedAt(row.getUpdatedAt())
            .version(row.getVersion())
            .build();
    }

    TicketSummary summary(TicketsRecord row, List<String> tags, List<String> assignees,
                          @Nullable TicketRepliesRecord lastReply, StaffNames staffNames) {
        return TicketSummary.builder()
            .id(row.getId())
            .type(TicketCategory.fromStored(row.getType()))
            .subject(row.getSubject())
            .status(TicketStatus.fromStored(row.getStatus()))
            .priority(TicketPriority.fromStored(row.getPriority()))
            .creatorUuid(row.getCreatorUuid())
            .creatorName(row.getCreatorName())
            .reportedPlayer(row.getReportedPlayerName())
            .reportedPlayerUuid(row.getReportedPlayerUuid())
            .tags(List.copyOf(tags))
            .assignedTo(List.copyOf(assignees))
            .locked(row.getIsLocked())
            .hidden(row.getIsHidden())
            .appealWorkflowStatus(workflowStatus(row.getAppealWorkflowStatus()))
            .appealPunishmentId(row.getAppealPunishmentId())
            .publicAccessKey(row.getPublicAccessKey())
            .replyCount(row.getReplyCount())
            .lastReply(lastReply == null ? null : reply(lastReply, staffNames))
            .createdAt(row.getCreatedAt())
            .updatedAt(row.getUpdatedAt())
            .version(row.getVersion())
            .build();
    }

    TicketReply reply(TicketRepliesRecord row, StaffNames staffNames) {
        return TicketReply.builder()
            .id(row.getId())
            .name(staffNames.current(row.getAuthorId(), row.getAuthorName()))
            .authorId(row.getAuthorId())
            .avatar(row.getAvatar())
            .content(row.getContent())
            .type(row.getType())
            .staff(row.getIsStaff())
            .action(row.getAction())
            .attachments(attachments(row.getAttachmentsJson()))
            .creatorIdentifier(row.getCreatorIdentifier())
            .created(row.getCreatedAt())
            .build();
    }

    private TicketNote note(TicketNotesRecord row, StaffNames staffNames) {
        return TicketNote.builder()
            .text(row.getBody())
            .issuerName(staffNames.current(row.getIssuerId(), row.getIssuerName()))
            .issuerId(row.getIssuerId())
            .issuerAvatar(row.getIssuerAvatar())
            .attachments(attachments(row.getAttachmentsJson()))
            .date(row.getCreatedAt())
            .build();
    }

    int storedCharacters(TicketReply reply) {
        return codePoints(reply.getContent()) + codePoints(attachmentsJson(reply.getAttachments()));
    }

    int storedCharacters(TicketNote note) {
        return codePoints(note.getText()) + codePoints(attachmentsJson(note.getAttachments()));
    }

    private static int codePoints(@Nullable String value) {
        return value == null ? 0 : value.codePointCount(0, value.length());
    }

    @Nullable
    private String attachmentsJson(@Nullable List<Object> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            return null;
        }
        TicketAttachmentLimits.require(attachments, json);
        return json.write(attachments);
    }

    private List<Object> attachments(@Nullable String stored) {
        List<Object> attachments = json.read(stored, ATTACHMENTS);
        return attachments == null ? new ArrayList<>() : new ArrayList<>(attachments);
    }

    @Nullable
    private String analysisJson(@Nullable AIAnalysisResult analysis) {
        return analysis == null ? null : json.write(StoredAnalysis.of(analysis));
    }

    @Nullable
    private AIAnalysisResult analysis(@Nullable String stored) {
        StoredAnalysis analysis = json.read(stored, StoredAnalysis.class);
        return analysis == null ? null : analysis.toResult();
    }

    @Nullable
    private static String appealPunishmentId(@Nullable Map<String, Object> data) {
        return reference(TICKETS.APPEAL_PUNISHMENT_ID, AppealSubject.punishmentIdOf(data).orElse(null));
    }

    @Nullable
    private static String reference(TableField<?, String> field, @Nullable String value) {
        return value != null && TextLimits.canMatch(field, value) ? TextLimits.require(field, value) : null;
    }

    @Nullable
    private static Field<Instant> closedAt(TicketStatus status, Instant changedAt) {
        return status.isTerminal() ? DSL.coalesce(TICKETS.CLOSED_AT, DSL.val(changedAt, TICKETS.CLOSED_AT)) : null;
    }

    @Nullable
    private static String idOf(@Nullable AppealWorkflowStatus status) {
        return status == null ? null : status.getId();
    }

    @Nullable
    private static AppealWorkflowStatus workflowStatus(@Nullable String stored) {
        return stored == null ? null : AppealWorkflowStatus.fromStored(stored);
    }

    private static void putIfPresent(Map<Field<?>, Object> changes, Field<?> field, @Nullable Object value) {
        if (value != null) {
            changes.put(field, value);
        }
    }
}
