package gg.modl.backend.ticket.service;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.content.AttachmentUrls;
import gg.modl.backend.ticket.settings.TicketFormSettings;
import gg.modl.backend.ticket.settings.TicketFormSettingsService;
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
import gg.modl.backend.ticket.assignment.TicketAssigneeUtil;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import gg.modl.backend.ticket.access.ContactEmailPolicy;
import gg.modl.backend.ticket.assignment.TicketAssigneeReplacement;
import gg.modl.backend.ticket.content.TicketContentService;
import gg.modl.backend.ticket.content.TicketDataKeys;
import gg.modl.backend.ticket.content.TicketInputLimits;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.media.TicketUploads;
import gg.modl.backend.ticket.notification.TicketNotificationService;
import gg.modl.backend.ticket.notification.TicketOpenedAnnouncer;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;

@Service
@RequiredArgsConstructor
public class TicketService {
    private static final String NOT_FOUND_MESSAGE = "Ticket not found";
    private static final String ALREADY_SUBMITTED = "TICKET_ALREADY_SUBMITTED";
    private static final String REPLY_ALREADY_SENT = "TICKET_REPLY_ALREADY_SENT";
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
    private final TicketAssigneeReplacement assigneeReplacement;
    private final TicketPanelInvalidation panelInvalidation;
    private final PanelActionAuditor auditor;
    private final TicketClosureListener closureListener;
    private final IssuerNameResolver issuerNames;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public TicketResponse toResponse(Server server, Ticket ticket) {
        return ticketResponseAssembler.toTicketResponse(server, ticket);
    }

    public Optional<Ticket> getTicketRaw(Server server, String ticketId) {
        return ticketRepository.findById(ticketId);
    }

    public TicketResponse createTicket(Server server, CreateTicketRequest request) {
        requireWithinLimits(request);
        TicketCategory category = TicketCategory.fromRequest(request.type());
        TicketCategories.requireOpenableAsTicket(category);
        String creatorEmail = contactEmailPolicy.accept(request.creatorEmail(), contactEmailPolicy.forTickets());
        boolean emailAuth = Boolean.TRUE.equals(request.emailAuthEnabled()) || requiresEmailAuth(server, category);
        List<Object> requestedAttachments = contentService.normalizeAttachments(request.attachments());
        boolean opens = category.isReport() || hasSubject(request);

        Ticket created = unitOfWork.write(() -> {
            TicketUploads.Attached uploads = opens
                ? ticketUploads.attach(requestedAttachments, request.formData())
                : new TicketUploads.Attached(requestedAttachments, request.formData());
            Ticket ticket = newTicket(request, category, opens, creatorEmail, emailAuth, uploads, clock.instant());
            Ticket saved = ticketInserter.insertNew(server, category.getTicketPrefix(), ticket);
            if (opens) {
                openedAnnouncer.opened(server, saved);
            }
            return saved;
        });
        return ticketResponseAssembler.toTicketResponse(server, created);
    }

    private static void requireWithinLimits(CreateTicketRequest request) {
        TicketInputLimits.requireLine("subject", request.subject());
        TicketInputLimits.requireLine("creatorIdentifier", request.creatorIdentifier());
        TicketInputLimits.requireMessage("description", request.description());
        TicketInputLimits.requireForm("formData", request.formData());
        TicketInputLimits.requireAnswers(request.formData());
        TicketInputLimits.requireLabels("fieldLabels", request.fieldLabels());
        TicketInputLimits.requireAttachments(request.attachments());
    }

    private static void requireWithinLimits(SubmitTicketFormRequest request) {
        TicketInputLimits.requireLine("subject", request.subject());
        TicketInputLimits.requireLine("creatorIdentifier", request.creatorIdentifier());
        TicketInputLimits.requireForm("formData", request.formData());
        TicketInputLimits.requireAnswers(request.formData());
        TicketInputLimits.requireLabels("fieldLabels", request.fieldLabels());
        TicketInputLimits.requireAttachments(request.attachments());
    }

    private static boolean hasSubject(CreateTicketRequest request) {
        return request.subject() != null && !request.subject().isBlank();
    }

    private Ticket newTicket(CreateTicketRequest request, TicketCategory category, boolean opens,
                             @Nullable String creatorEmail, boolean emailAuth, TicketUploads.Attached uploads,
                             Instant now) {
        TicketContentService.FormDataProcessingResult formData = contentService.processFormDataForContent(uploads.formData());
        List<Object> attachments = contentService.mergeAttachments(uploads.attachments(), formData.attachments());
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

        return Ticket.builder()
            .type(category)
            .subject(hasSubject(request) ? request.subject() : category.getDisplayName())
            .status(opens ? TicketStatus.OPEN : TicketStatus.UNFINISHED)
            .appealWorkflowStatus(category.isAppeal() ? AppealWorkflowStatus.OPEN : null)
            .creatorName(creatorName)
            .creatorUuid(UuidUtils.normalizeIfPresent(request.creatorUuid()))
            .reportedPlayer(request.reportedPlayerName())
            .reportedPlayerUuid(UuidUtils.normalizeIfPresent(request.reportedPlayerUuid()))
            .tags(request.tags() != null ? new ArrayList<>(request.tags()) : new ArrayList<>())
            .replies(replies)
            .formData(uploads.formData() != null ? new LinkedHashMap<>(uploads.formData()) : null)
            .data(data)
            .locked(false)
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
            Ticket ticket = requireTicket(ticketId);
            if (repeatsStoredReply(ticket, request.newReply())) {
                return ticket;
            }
            Ticket applied = applyUpdate(server, ticket, request, staffEmail);
            auditor.recordStaffAction(server, staffEmail, "Updated ticket " + applied.getId() + " (" + TicketChange.describe(changes) + ")");
            return applied;
        });
        return ticketResponseAssembler.toTicketResponse(server, updated);
    }

    private static void requireWithinLimits(UpdateTicketRequest request) {
        if (request.data() != null && request.data().size() > RequestValidationLimits.TICKET_DATA_MAX_ENTRIES) {
            throw new ValidationException("data exceeds maximum of " + RequestValidationLimits.TICKET_DATA_MAX_ENTRIES + " entries");
        }
        requireAssigneeLengths(request.assignedTo());
    }

    private static void requireAssigneeLengths(@Nullable List<String> assignees) {
        if (assignees != null && assignees.stream().anyMatch(
            assignee -> TextLimits.exceeds(assignee, RequestValidationLimits.TICKET_ASSIGNEE_MAX_LENGTH))) {
            throw new ValidationException("assignee exceeds maximum length of " + RequestValidationLimits.TICKET_ASSIGNEE_MAX_LENGTH);
        }
    }

    private Ticket applyUpdate(Server server, Ticket ticket, UpdateTicketRequest request, @Nullable String staffEmail) {
        String id = ticket.getId();
        if (request.data() != null) {
            TicketDataKeys.requireProtectedUnchanged(ticket.getData(), request.data());
        }
        Instant now = clock.instant();
        TicketStatus status = requestedStatus(ticket.getStatus(), request);
        TicketReply reply = request.newReply() != null ? identifiedReply(request.newReply(), now) : null;
        if (reply != null) {
            replyAppender.requireOpenForStaffReply(ticket, status);
        }
        TicketNote note = request.newNote() != null ? ticketMessages.requestedNote(request.newNote(), request.issuerName(), now) : null;
        if (note != null) {
            note.setAttachments(ticketUploads.attach(note.getAttachments()));
        }

        Map<String, Object> data = request.data() != null && !request.data().isEmpty()
            ? TicketData.merged(ticket.getData(), request.data())
            : null;
        appealTransition(id, ticket.getType(), ticket.appealedPunishmentId().orElse(null), ticket.getAppealWorkflowStatus(), status)
            .ifPresent(appealTransitions::requireReopenable);
        if (status != null || request.hidden() != null || data != null || reply != null) {
            TicketHeaderPatch.TicketHeaderPatchBuilder patch = status != null
                ? TicketLifecycle.change(ticket.getType(), ticket.getAppealWorkflowStatus(), status, now)
                : TicketHeaderPatch.builder().updatedAt(now);
            ticketRepository.updateHeader(id, ticket.getVersion(), patch.hidden(request.hidden()).data(data).build());
        }

        TicketReply storedReply = reply != null ? replyAppender.appendToDecidedTicket(id, reply, now) : null;
        if (note != null) {
            ticketRepository.appendNote(id, note, now);
        }
        if (request.assignedTo() != null) {
            assigneeReplacement.replace(server, List.of(id), TicketAssigneeUtil.normalizeCollection(request.assignedTo()), now);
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

    private TicketReply identifiedReply(AddReplyRequest request, Instant now) {
        TicketReply reply = ticketMessages.staffReply(request, now);
        return request.id() == null ? reply : reply.toBuilder().id(request.id()).build();
    }

    private static boolean repeatsStoredReply(Ticket ticket, @Nullable AddReplyRequest reply) {
        if (reply == null || reply.id() == null) {
            return false;
        }
        Optional<TicketReply> stored = ticket.getReplies().stream()
            .filter(candidate -> reply.id().equals(candidate.getId()))
            .findFirst();
        if (stored.isPresent() && !isSameReply(stored.get(), reply)) {
            throw new ConflictException("An earlier version of this reply is already on the ticket", REPLY_ALREADY_SENT);
        }
        return stored.isPresent();
    }

    private static boolean isSameReply(TicketReply stored, AddReplyRequest reply) {
        return stored.isStaff()
            && Objects.equals(stored.getContent(), reply.content())
            && Objects.equals(stored.getAction(), reply.action())
            && AttachmentUrls.all(stored.getAttachments()).equals(AttachmentUrls.all(reply.attachments()));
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

    public int bulkUpdateTickets(Server server, BulkTicketUpdateRequest request, @Nullable String staffEmail) {
        Set<TicketChange> changes = TicketChange.requestedBy(request);
        if (changes.isEmpty()) {
            return 0;
        }
        requireAssigneeLengths(request.assignees());
        changeAuthorizer.requirePermitted(server, staffEmail, changes);
        List<String> assignees = request.assignees() != null ? TicketAssigneeUtil.normalizeCollection(request.assignees()) : null;
        return unitOfWork.write(() -> {
            List<TicketSummary> tickets = ticketRepository.findSummaries(request.ticketIds());
            appealTransitions.lockPunishmentsReopenedBy(tickets.stream()
                .map(ticket -> bulkAppealTransition(ticket, request))
                .flatMap(Optional::stream)
                .toList());
            Instant now = clock.instant();
            List<ClosedTicket> closed = new ArrayList<>();
            for (TicketSummary ticket : tickets) {
                if (applyBulkUpdate(ticket, request, now)) {
                    closed.add(ClosedTicket.of(ticket));
                }
            }
            if (!closed.isEmpty()) {
                PunishmentIssuer closedBy = issuerNames.panelIssuer(server, staffEmail);
                closed.forEach(closedTicket -> closureListener.closedWithoutAction(closedTicket, closedBy));
                unitOfWork.afterCommit(() -> closed.forEach(closedTicket -> ticketRepository.findById(closedTicket.id())
                    .ifPresent(reloaded -> notificationService.notifyTicketClosed(server, reloaded))));
            }
            if (assignees != null) {
                assigneeReplacement.replace(server, tickets.stream().map(TicketSummary::getId).toList(), assignees, now);
            }
            auditor.recordStaffAction(server, staffEmail, "Bulk updated " + tickets.size() + " ticket(s)");
            return tickets.size();
        });
    }

    private boolean applyBulkUpdate(TicketSummary ticket, BulkTicketUpdateRequest request, Instant now) {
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

        Map<String, Object> formDataOfDraftAndSubmission = TicketData.merged(ticket.getFormData(),
            request.formData() != null ? request.formData() : Map.of());
        TicketInputLimits.requireForm("formData", formDataOfDraftAndSubmission);
        ticket.getReplies().stream().findFirst().ifPresent(opening -> ticketUploads.attach(opening.getAttachments()));
        TicketUploads.Attached uploads =
            ticketUploads.attach(contentService.normalizeAttachments(request.attachments()), formDataOfDraftAndSubmission);
        Map<String, Object> storedFormData = uploads.formData();
        ticketRepository.updateHeader(ticket.getId(), ticket.getVersion(), TicketHeaderPatch.builder()
            .updatedAt(now)
            .createdAt(now)
            .status(TicketStatus.OPEN)
            .locked(false)
            .subject(request.subject() != null && !request.subject().isBlank() ? request.subject() : null)
            .emailAuthEnabled(emailAuth)
            .data(data)
            .formData(storedFormData == null || storedFormData.isEmpty() ? null : storedFormData)
            .build());

        TicketContentService.FormDataProcessingResult formData = contentService.processFormDataForContent(storedFormData);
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

    public Ticket requireTicket(String ticketId) {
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

    private static TicketStatus statusForLock(TicketStatus current, boolean locked) {
        if (locked) {
            return TicketStatus.CLOSED;
        }
        return current == TicketStatus.UNFINISHED ? TicketStatus.UNFINISHED : TicketStatus.OPEN;
    }
}
