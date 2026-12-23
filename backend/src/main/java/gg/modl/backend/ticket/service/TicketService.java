package gg.modl.backend.ticket.service;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.player.service.IssuerNameResolver;
import gg.modl.backend.player.service.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.TicketFormSettings;
import gg.modl.backend.settings.service.TicketFormSettingsService;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketNote;
import gg.modl.backend.ticket.data.TicketPriority;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.dto.request.AddReplyRequest;
import gg.modl.backend.ticket.dto.request.BulkTicketUpdateRequest;
import gg.modl.backend.ticket.dto.request.CreateTicketRequest;
import gg.modl.backend.ticket.dto.request.SubmitTicketFormRequest;
import gg.modl.backend.ticket.dto.request.UpdateTicketRequest;
import gg.modl.backend.ticket.dto.response.TicketResponse;
import gg.modl.backend.ticket.repository.TicketHeaderPatch;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.repository.TicketSummary;
import gg.modl.backend.ticket.util.TicketAssigneeUtil;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TicketService {
    private static final String NOT_FOUND_MESSAGE = "Ticket not found";
    private static final String ALREADY_SUBMITTED = "TICKET_ALREADY_SUBMITTED";
    public static final String REPORT_NOT_OPEN = "REPORT_NOT_OPEN";
    private static final String DEFAULT_CREATOR_NAME = "API User";
    private static final String NO_CHANGE_REQUESTED = "No ticket change requested";

    private final TicketRepository ticketRepository;
    private final TicketResponseAssembler ticketResponseAssembler;
    private final TicketFormSettingsService ticketFormSettingsService;
    private final TicketNotificationService notificationService;
    private final TicketInserter ticketInserter;
    private final TicketContentService contentService;
    private final TicketMessages ticketMessages;
    private final TicketUploads ticketUploads;
    private final TicketOpenedAnnouncer openedAnnouncer;
    private final ContactEmailPolicy contactEmailPolicy;
    private final TicketChangeAuthorizer changeAuthorizer;
    private final AppealWorkflowTransitionService appealTransitions;
    private final ReportCloser reportCloser;
    private final TicketReplyAppender replyAppender;
    private final TicketPanelInvalidation panelInvalidation;
    private final PanelActionAuditor auditor;
    private final TicketClosureListener closureListener;
    private final IssuerNameResolver issuerNames;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public TicketResponse getTicketById(Server server, String ticketId) {
        return ticketResponseAssembler.toTicketResponse(server, requireTicket(ticketId));
    }

    public TicketResponse toResponse(Server server, Ticket ticket) {
        return ticketResponseAssembler.toTicketResponse(server, ticket);
    }

    public Optional<Ticket> getTicketRaw(Server server, String ticketId) {
        return ticketRepository.findById(ticketId);
    }

    public TicketResponse createTicket(Server server, CreateTicketRequest request) {
        return createTicketInternal(server, request, false);
    }

    public TicketResponse createUnfinishedTicket(Server server, CreateTicketRequest request) {
        return createTicketInternal(server, request, true);
    }

    private TicketResponse createTicketInternal(Server server, CreateTicketRequest request, boolean forceUnfinished) {
        requireWithinLimits(request);
        TicketCategory category = TicketCategory.fromRequest(request.type());
        TicketCategories.requireOpenableAsTicket(category);
        String creatorEmail = contactEmailPolicy.accept(request.creatorEmail(), contactEmailPolicy.forTickets());
        boolean emailAuth = Boolean.TRUE.equals(request.emailAuthEnabled()) || requiresEmailAuth(server, category);
        List<Object> requestedAttachments = contentService.normalizeAttachments(request.attachments());

        Ticket created = unitOfWork.write(() -> {
            TicketUploads.Attached uploads = ticketUploads.attach(requestedAttachments, request.formData());
            Ticket ticket = newTicket(request, category, forceUnfinished, creatorEmail, emailAuth, uploads, clock.instant());
            Ticket saved = ticketInserter.insertNew(server, category.getTicketPrefix(), ticket);
            if (saved.getStatus() == TicketStatus.OPEN) {
                openedAnnouncer.opened(server, saved);
            }
            return saved;
        });
        return ticketResponseAssembler.toTicketResponse(server, created);
    }

    private static void requireWithinLimits(CreateTicketRequest request) {
        TicketInputLimits.requireLine("subject", request.subject());
        TicketInputLimits.requireLine("creatorIdentifier", request.creatorIdentifier());
        TicketInputLimits.requireText("description", request.description());
        TicketInputLimits.requireForm("formData", request.formData());
        TicketInputLimits.requireForm("fieldLabels", request.fieldLabels());
        TicketInputLimits.requireAttachments(request.attachments());
    }

    private static void requireWithinLimits(SubmitTicketFormRequest request) {
        TicketInputLimits.requireLine("subject", request.subject());
        TicketInputLimits.requireLine("creatorIdentifier", request.creatorIdentifier());
        TicketInputLimits.requireForm("formData", request.formData());
        TicketInputLimits.requireForm("fieldLabels", request.fieldLabels());
        TicketInputLimits.requireAttachments(request.attachments());
    }

    private Ticket newTicket(CreateTicketRequest request, TicketCategory category, boolean forceUnfinished,
                             @Nullable String creatorEmail, boolean emailAuth, TicketUploads.Attached uploads,
                             Instant now) {
        TicketContentService.FormDataProcessingResult formData = contentService.processFormDataForContent(uploads.formData());
        List<Object> attachments = contentService.mergeAttachments(uploads.attachments(), formData.attachments());
        boolean hasSubject = request.subject() != null && !request.subject().isBlank();
        TicketStatus status = !forceUnfinished && (category.isReport() || hasSubject)
            ? TicketStatus.OPEN
            : TicketStatus.UNFINISHED;
        String creatorName = request.creatorName() != null ? request.creatorName() : DEFAULT_CREATOR_NAME;

        Map<String, Object> data = new LinkedHashMap<>();
        if (creatorEmail != null) {
            data.put(TicketDataKeys.CREATOR_EMAIL, creatorEmail);
        }
        if (request.creatorIdentifier() != null) {
            data.put(TicketDataKeys.CREATOR_IDENTIFIER, request.creatorIdentifier());
        }

        List<TicketReply> replies = new ArrayList<>();
        String content = contentService.buildTicketContent(request, formData.formData());
        if (!content.isBlank() || !attachments.isEmpty()) {
            replies.add(openingReply(creatorName, content, attachments, request.creatorIdentifier(), now));
        }

        List<Map<String, Object>> chat = request.chatMessages();
        return Ticket.builder()
            .type(category)
            .subject(hasSubject ? request.subject() : category.getDisplayName())
            .status(status)
            .appealWorkflowStatus(category.isAppeal() ? AppealWorkflowStatus.OPEN : null)
            .creatorName(creatorName)
            .creatorUuid(UuidUtils.normalizeIfPresent(request.creatorUuid()))
            .reportedPlayer(request.reportedPlayerName())
            .reportedPlayerUuid(UuidUtils.normalizeIfPresent(request.reportedPlayerUuid()))
            .tags(request.tags() != null ? new ArrayList<>(request.tags()) : new ArrayList<>())
            .replies(replies)
            .chatMessages(chat == null || chat.isEmpty() ? null : contentService.sanitizeChatMessages(chat, now))
            .formData(uploads.formData() != null ? new LinkedHashMap<>(uploads.formData()) : null)
            .data(data)
            .locked(status.isTerminal())
            .priority(TicketPriority.resolveOrDefault(request.priority()))
            .emailAuthEnabled(emailAuth)
            .created(now)
            .updatedAt(now)
            .build();
    }

    public TicketResponse updateTicket(Server server, String ticketId, UpdateTicketRequest request, @Nullable String staffEmail) {
        Set<TicketChange> changes = TicketChange.requestedBy(request);
        if (changes.isEmpty()) {
            throw new ValidationException(NO_CHANGE_REQUESTED);
        }
        requireWithinLimits(request);
        changeAuthorizer.requirePermitted(server, staffEmail, changes);
        Ticket updated = unitOfWork.write(() -> {
            Ticket applied = applyUpdate(server, ticketId, request, staffEmail);
            auditor.recordStaffAction(server, staffEmail, "Updated ticket " + applied.getId() + " (" + TicketChange.describe(changes) + ")");
            return applied;
        });
        return ticketResponseAssembler.toTicketResponse(server, updated);
    }

    private static void requireWithinLimits(UpdateTicketRequest request) {
        List<String> tags = request.tags();
        if (tags != null) {
            if (tags.size() > RequestValidationLimits.TICKET_TAGS_MAX_ENTRIES) {
                throw new ValidationException("tags exceeds maximum of " + RequestValidationLimits.TICKET_TAGS_MAX_ENTRIES + " entries");
            }
            if (tags.stream().anyMatch(tag -> tag != null && tag.length() > RequestValidationLimits.TICKET_TAG_MAX_LENGTH)) {
                throw new ValidationException("tag exceeds maximum length of " + RequestValidationLimits.TICKET_TAG_MAX_LENGTH);
            }
        }
        if (request.data() != null && request.data().size() > RequestValidationLimits.TICKET_DATA_MAX_ENTRIES) {
            throw new ValidationException("data exceeds maximum of " + RequestValidationLimits.TICKET_DATA_MAX_ENTRIES + " entries");
        }
        List<String> assignees = request.assignedTo();
        if (assignees != null && assignees.stream().anyMatch(
            assignee -> assignee.codePointCount(0, assignee.length()) > RequestValidationLimits.TICKET_ASSIGNEE_MAX_LENGTH)) {
            throw new ValidationException("assignee exceeds maximum length of " + RequestValidationLimits.TICKET_ASSIGNEE_MAX_LENGTH);
        }
    }

    private Ticket applyUpdate(Server server, String ticketId, UpdateTicketRequest request, @Nullable String staffEmail) {
        Ticket ticket = requireTicket(ticketId);
        String id = ticket.getId();
        if (request.data() != null) {
            TicketDataKeys.requireProtectedUnchanged(ticket.getData(), request.data());
        }
        Instant now = clock.instant();
        TicketStatus status = requestedStatus(ticket.getStatus(), request);
        TicketReply reply = request.newReply() != null ? ticketMessages.staffReply(request.newReply(), now) : null;
        if (reply != null) {
            replyAppender.requireOpenForStaffReply(ticket, status);
        }
        TicketNote note = request.newNote() != null ? ticketMessages.requestedNote(request.newNote(), request.issuerName(), now) : null;
        if (note != null) {
            note.setAttachments(ticketUploads.attach(note.getAttachments()));
        }

        Map<String, Object> data = request.data() != null && !request.data().isEmpty()
            ? merged(ticket.getData(), request.data())
            : null;
        appealTransition(id, ticket.getType(), ticket.appealedPunishmentId().orElse(null), ticket.getAppealWorkflowStatus(), status)
            .ifPresent(appealTransitions::requireReopenable);
        if (status != null || request.hidden() != null || data != null || reply != null) {
            TicketHeaderPatch.TicketHeaderPatchBuilder patch = status != null
                ? TicketLifecycle.change(ticket.getType(), ticket.getAppealWorkflowStatus(), status, now)
                : TicketHeaderPatch.builder().updatedAt(now);
            ticketRepository.updateHeader(id, ticket.getVersion(), patch.hidden(request.hidden()).data(data).build());
        }
        if (request.tags() != null) {
            replaceTags(ticket, request.tags(), now);
        }
        if (request.assignedTo() != null) {
            ticketRepository.replaceAssignees(id, TicketAssigneeUtil.normalizeCollection(request.assignedTo()), now);
        }

        TicketReply storedReply = reply != null ? replyAppender.appendToDecidedTicket(id, reply, now) : null;
        if (note != null) {
            ticketRepository.appendNote(id, note, now);
        }

        Ticket saved = requireTicket(id);
        if (storedReply != null) {
            unitOfWork.afterCommit(() -> notificationService.notifyTicketReply(server, saved, storedReply));
        }
        if (!ticket.getStatus().isTerminal() && saved.getStatus().isTerminal()) {
            closureListener.closedWithoutAction(ClosedTicket.of(saved), issuerNames.panelIssuer(server, staffEmail));
            unitOfWork.afterCommit(() -> notificationService.notifyTicketClosed(server, saved));
        }
        return saved;
    }

    @Nullable
    private static TicketStatus requestedStatus(TicketStatus current, UpdateTicketRequest request) {
        TicketStatus requested = request.status() != null ? TicketStatus.fromRequest(request.status()) : null;
        if (request.locked() == null) {
            return requested;
        }
        return statusForLock(requested != null ? requested : current, request.locked());
    }

    private static Optional<AppealTransition> appealTransition(String id, TicketCategory type,
                                                              @Nullable String appealedPunishmentId,
                                                              @Nullable AppealWorkflowStatus workflow,
                                                              @Nullable TicketStatus status) {
        if (type != TicketCategory.APPEAL || status == null) {
            return Optional.empty();
        }
        return Optional.of(new AppealTransition(
            id, appealedPunishmentId, workflow, AppealWorkflowStatus.afterLifecycleChange(workflow, status)));
    }

    private static Optional<AppealTransition> bulkAppealTransition(TicketSummary ticket, BulkTicketUpdateRequest request) {
        return appealTransition(ticket.getId(), ticket.getType(), ticket.getAppealPunishmentId(),
            ticket.getAppealWorkflowStatus(), bulkStatus(ticket, request));
    }

    @Nullable
    private static TicketStatus bulkStatus(TicketSummary ticket, BulkTicketUpdateRequest request) {
        return request.locked() != null ? statusForLock(ticket.getStatus(), request.locked()) : null;
    }

    private void replaceTags(Ticket ticket, List<String> tags, Instant now) {
        List<String> removed = ticket.getTags().stream().filter(tag -> !tags.contains(tag)).toList();
        ticketRepository.removeTags(ticket.getId(), removed, now);
        ticketRepository.addTags(ticket.getId(), tags, now);
    }

    public int bulkUpdateTickets(Server server, BulkTicketUpdateRequest request, @Nullable String staffEmail) {
        if (!hasBulkChanges(request)) {
            return 0;
        }
        changeAuthorizer.requirePermitted(server, staffEmail, TicketChange.requestedBy(request));
        List<String> assignees = request.assignTo() != null ? TicketAssigneeUtil.normalizeAssignment(request.assignTo()) : null;
        return unitOfWork.write(() -> {
            List<TicketSummary> tickets = ticketRepository.findSummaries(request.ticketIds());
            appealTransitions.lockPunishmentsReopenedBy(tickets.stream()
                .map(ticket -> bulkAppealTransition(ticket, request))
                .flatMap(Optional::stream)
                .toList());
            Instant now = clock.instant();
            List<ClosedTicket> closed = new ArrayList<>();
            for (TicketSummary ticket : tickets) {
                if (applyBulkUpdate(ticket, request, assignees, now)) {
                    closed.add(ClosedTicket.of(ticket));
                }
            }
            if (!closed.isEmpty()) {
                PunishmentIssuer closedBy = issuerNames.panelIssuer(server, staffEmail);
                closed.forEach(closedTicket -> closureListener.closedWithoutAction(closedTicket, closedBy));
                unitOfWork.afterCommit(() -> closed.forEach(closedTicket -> ticketRepository.findById(closedTicket.id())
                    .ifPresent(reloaded -> notificationService.notifyTicketClosed(server, reloaded))));
            }
            auditor.recordStaffAction(server, staffEmail, "Bulk updated " + tickets.size() + " ticket(s)");
            return tickets.size();
        });
    }

    private static boolean hasBulkChanges(BulkTicketUpdateRequest request) {
        return request.locked() != null
            || request.hidden() != null
            || request.assignTo() != null
            || (request.addLabels() != null && !request.addLabels().isEmpty())
            || (request.removeLabels() != null && !request.removeLabels().isEmpty());
    }

    private boolean applyBulkUpdate(TicketSummary ticket, BulkTicketUpdateRequest request,
                                    @Nullable List<String> assignees, Instant now) {
        String id = ticket.getId();
        TicketStatus status = bulkStatus(ticket, request);
        bulkAppealTransition(ticket, request).ifPresent(appealTransitions::requireReopenableOnLockedPunishment);
        if (status != null || request.hidden() != null) {
            TicketHeaderPatch.TicketHeaderPatchBuilder patch = status != null
                ? TicketLifecycle.change(ticket.getType(), ticket.getAppealWorkflowStatus(), status, now)
                : TicketHeaderPatch.builder().updatedAt(now);
            ticketRepository.updateHeader(id, ticket.getVersion(), patch.hidden(request.hidden()).build());
        }
        if (request.addLabels() != null && !request.addLabels().isEmpty()) {
            ticketRepository.addTags(id, request.addLabels(), now);
        }
        if (request.removeLabels() != null && !request.removeLabels().isEmpty()) {
            ticketRepository.removeTags(id, request.removeLabels(), now);
        }
        if (assignees != null) {
            ticketRepository.replaceAssignees(id, assignees, now);
        }
        return status != null && status.isTerminal() && !ticket.getStatus().isTerminal();
    }

    public TicketResponse submitTicketForm(Server server, String ticketId, SubmitTicketFormRequest request, boolean emailVerified) {
        requireWithinLimits(request);
        String requestedEmail = Optional
            .ofNullable(contactEmailPolicy.accept(request.creatorEmail(), contactEmailPolicy.forTickets()))
            .orElseGet(() -> contentService.legacyFormDataEmail(request.formData()));
        Ticket submitted = unitOfWork.write(() -> applySubmission(server, ticketId, request, requestedEmail, emailVerified));
        return ticketResponseAssembler.toTicketResponse(server, submitted);
    }

    private Ticket applySubmission(Server server, String ticketId, SubmitTicketFormRequest request,
                                   @Nullable String requestedEmail, boolean emailVerified) {
        Ticket ticket = requireTicket(ticketId);
        if (ticket.isLocked() || ticket.getStatus() != TicketStatus.UNFINISHED || ticket.getType() == TicketCategory.APPEAL) {
            throw new ConflictException("This ticket was already submitted", ALREADY_SUBMITTED);
        }
        Instant now = clock.instant();
        boolean emailAuth = ticket.isEmailAuthEnabled()
            || optsIntoEmailAuth(request) || requiresEmailAuth(server, ticket.getType());

        Map<String, Object> data = new LinkedHashMap<>();
        if (ticket.getData() != null) {
            data.putAll(ticket.getData());
        }
        Object existingEmail = data.get(TicketDataKeys.CREATOR_EMAIL);
        if (requestedEmail != null && (existingEmail == null || emailVerified)) {
            data.put(TicketDataKeys.CREATOR_EMAIL, requestedEmail);
        }
        if (request.creatorIdentifier() != null) {
            data.put(TicketDataKeys.CREATOR_IDENTIFIER, request.creatorIdentifier());
        }
        if (emailAuth) {
            data.put(TicketDataKeys.EMAIL_AUTH_ENABLED, true);
        }

        TicketUploads.Attached uploads =
            ticketUploads.attach(contentService.normalizeAttachments(request.attachments()), request.formData());
        Map<String, Object> submittedFormData = uploads.formData();
        Map<String, Object> storedFormData = submittedFormData == null || submittedFormData.isEmpty()
            ? null
            : merged(ticket.getFormData(), submittedFormData);
        TicketInputLimits.requireForm("formData", storedFormData);
        ticketRepository.updateHeader(ticket.getId(), ticket.getVersion(), TicketHeaderPatch.builder()
            .updatedAt(now)
            .status(TicketStatus.OPEN)
            .locked(false)
            .subject(request.subject() != null && !request.subject().isBlank() ? request.subject() : null)
            .emailAuthEnabled(emailAuth)
            .data(data)
            .formData(storedFormData)
            .build());

        TicketContentService.FormDataProcessingResult formData = contentService.processFormDataForContent(uploads.formData());
        List<Object> attachments = contentService.mergeAttachments(uploads.attachments(), formData.attachments());
        if (ticket.getReplies().isEmpty()) {
            String content = contentService.buildFormDataContent(formData.formData(), request.fieldLabels());
            if (!content.isBlank() || !attachments.isEmpty()) {
                String author = ticket.getCreatorName() != null ? ticket.getCreatorName() : "Player";
                ticketRepository.appendReply(
                    ticket.getId(), openingReply(author, content, attachments, request.creatorIdentifier(), now), now);
            }
        }
        Ticket submitted = requireTicket(ticket.getId());
        openedAnnouncer.opened(server, submitted);
        return submitted;
    }

    private static boolean optsIntoEmailAuth(SubmitTicketFormRequest request) {
        if (Boolean.TRUE.equals(request.emailAuthEnabled())) {
            return true;
        }
        Object formOptIn = request.formData() != null ? request.formData().get(TicketDataKeys.EMAIL_AUTH_ENABLED) : null;
        return formOptIn != null && Boolean.parseBoolean(formOptIn.toString());
    }

    public void closeTicketForPunishment(Server server, String ticketId, String punishedPlayerUuid, String issuerName) {
        unitOfWork.write(() -> {
            if (reportAbout(ticketId, punishedPlayerUuid).isPresent()) {
                reportCloser.closeForAction(server, ticketId, ticketMessages.staffReply(
                    issuerName, "Report accepted - punishment has been issued.", "report_accepted", null, clock.instant()));
            }
        });
    }

    public void closeReportWithReply(Server server, String ticketId, String punishedPlayerUuid, AddReplyRequest reply) {
        unitOfWork.write(() -> {
            boolean closed = reportAbout(ticketId, punishedPlayerUuid).isPresent()
                && reportCloser.closeForAction(server, ticketId, ticketMessages.staffReply(reply, clock.instant())).isPresent();
            if (!closed) {
                throw new ConflictException("This report is no longer open for this player, so nothing was issued",
                    REPORT_NOT_OPEN);
            }
        });
    }

    public void reopenTicketForPunishment(Server server, String ticketId, String punishedPlayerUuid, String issuerName) {
        unitOfWork.write(() -> reportAbout(ticketId, punishedPlayerUuid)
            .filter(ticket -> ticket.getStatus().isTerminal())
            .ifPresent(ticket -> {
                Instant now = clock.instant();
                ticketRepository.updateHeader(ticket.getId(), ticket.getVersion(),
                    TicketLifecycle.change(ticket.getType(), ticket.getAppealWorkflowStatus(), TicketStatus.OPEN, now).build());
                ticketRepository.appendReply(ticket.getId(),
                    TicketMessages.systemReply(issuerName, "Report reopened: removed from punishment.", "REOPENED", now), now);
                panelInvalidation.afterCommit(server, ticket.getId());
            }));
    }

    private Optional<TicketSummary> reportAbout(String ticketId, String playerUuid) {
        String punishedPlayer = UuidUtils.normalize(playerUuid);
        return ticketRepository.findSummaries(List.of(ticketId)).stream()
            .filter(ticket -> ticket.getType().isReport())
            .filter(ticket -> punishedPlayer.equals(UuidUtils.normalizeIfPresent(ticket.getReportedPlayerUuid())))
            .findFirst();
    }

    public Set<String> getPublicFormFieldIds(Server server, Ticket ticket) {
        if (ticket == null || ticket.getType() == null) {
            return Set.of();
        }
        TicketFormSettings.TicketForm form = ticketFormSettingsService.getFormByType(server, ticket.getType().getId());
        if (form == null || form.getFields() == null) {
            return Set.of();
        }
        return form.getFields().stream()
            .map(TicketFormSettings.FormField::getId)
            .filter(id -> id != null && !id.isBlank())
            .collect(Collectors.toSet());
    }

    private boolean requiresEmailAuth(Server server, TicketCategory category) {
        TicketFormSettings.TicketForm form = ticketFormSettingsService.getFormByType(server, category.getId());
        return form != null && form.isRequireEmailAuth();
    }

    private Ticket requireTicket(String ticketId) {
        return ticketRepository.findById(ticketId).orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND_MESSAGE));
    }

    private static TicketReply openingReply(String author, String content, List<Object> attachments,
                                            @Nullable String creatorIdentifier, Instant now) {
        return TicketReply.builder()
            .id(EntityIds.next())
            .name(author)
            .content(content)
            .type("user")
            .created(now)
            .staff(false)
            .attachments(attachments)
            .creatorIdentifier(creatorIdentifier)
            .build();
    }

    private static Map<String, Object> merged(@Nullable Map<String, Object> existing, Map<String, Object> changes) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (existing != null) {
            merged.putAll(existing);
        }
        merged.putAll(changes);
        return merged;
    }

    private static TicketStatus statusForLock(TicketStatus current, boolean locked) {
        if (locked) {
            return TicketStatus.CLOSED;
        }
        return current == TicketStatus.UNFINISHED ? TicketStatus.UNFINISHED : TicketStatus.OPEN;
    }
}
