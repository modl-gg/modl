package gg.modl.backend.ticket.service;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.attach.MemberScope;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.replay.service.ReplayReferenceUtil;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.backend.role.service.MinecraftIssuerAuthorizer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.access.PublicRecordAccessService;
import gg.modl.backend.ticket.content.ReplyText;
import gg.modl.backend.ticket.content.TicketDataKeys;
import gg.modl.backend.ticket.content.TicketMessages;
import gg.modl.backend.ticket.data.AppealWorkflowStatus;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketAuthor;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.ticket.data.TicketPriority;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.data.TicketStatus;
import gg.modl.backend.ticket.dto.request.MinecraftClaimTicketRequest;
import gg.modl.backend.ticket.dto.request.MinecraftCreateTicketRequest;
import gg.modl.backend.ticket.dto.response.MinecraftPlayerTicketView;
import gg.modl.backend.ticket.dto.response.MinecraftReportView;
import gg.modl.backend.ticket.dto.response.MinecraftTicketDetailReplyView;
import gg.modl.backend.ticket.dto.response.MinecraftTicketDetailView;
import gg.modl.backend.ticket.dto.response.MinecraftTicketListItemView;
import gg.modl.backend.ticket.dto.response.MinecraftTicketLookupView;
import gg.modl.backend.ticket.media.TicketEvidenceService;
import gg.modl.backend.ticket.media.TicketEvidenceService.MediaRef;
import gg.modl.backend.ticket.notification.TicketOpenedAnnouncer;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.repository.ListedTicket;
import gg.modl.backend.ticket.repository.ThreadDigest;
import gg.modl.backend.ticket.repository.TicketHeaderPatch;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MinecraftTicketService {
    private static final Pattern CHAT_LINE_PATTERN =
        Pattern.compile("^(?:(\\d{1,2}:\\d{2}:\\d{2})\\s+)?([^:]{1,48}):\\s(.*)$", Pattern.DOTALL);
    private static final DateTimeFormatter CHAT_TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm:ss");
    private static final Duration HALF_DAY = Duration.ofHours(12);
    private static final String STATUS_FILTER_ALL = "all";

    private final TicketRepository ticketRepository;
    private final TicketInserter ticketInserter;
    private final TicketEvidenceService evidence;
    private final TicketOpenedAnnouncer openedAnnouncer;
    private final TicketPublicLinks ticketPublicLinks;
    private final PublicRecordAccessService recordAccessService;
    private final MinecraftIssuerAuthorizer issuerAuthorizer;
    private final TicketMessages ticketMessages;
    private final TicketPanelInvalidation panelInvalidation;
    private final ReportCloser reportCloser;
    private final TicketClosureListener closureListener;
    private final PlayerTicketVisibility visibility;
    private final ApplicationEventPublisher events;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public Ticket createMinecraftTicket(Server server, MinecraftCreateTicketRequest request, List<String> voiceClipIds,
                                       Optional<MinecraftCredential> member) {
        return unitOfWork.write(() -> createWithEvidence(server, request, voiceClipIds, member, false));
    }

    public Ticket createUnfinishedMinecraftTicket(Server server, MinecraftCreateTicketRequest request) {
        return unitOfWork.write(() -> createWithEvidence(server, request, List.of(), Optional.empty(), true));
    }

    private Ticket createWithEvidence(Server server, MinecraftCreateTicketRequest request, List<String> voiceClipIds,
                                      Optional<MinecraftCredential> member, boolean unfinished) {
        String reportedUuid = UuidUtils.normalizeIfPresent(request.reportedPlayerUuid());
        List<MediaRef> requested = new ArrayList<>();
        Optional<MediaRef> replay = Optional.ofNullable(ReplayReferenceUtil.extractReplayId(request.replayUrl()))
            .map(replayId -> new MediaRef(MediaKind.REPLAY, replayId));
        replay.ifPresent(requested::add);
        voiceClipIds.forEach(id -> requested.add(new MediaRef(MediaKind.VOICE, id)));
        List<MediaRef> admitted = evidence.admitted(reportedUuid, requested, member.map(MemberScope::filing));
        Optional<String> externalReplay = member.isPresent() || replay.filter(evidence::knows).isPresent()
            ? Optional.empty()
            : ReplayReferenceUtil.webLink(request.replayUrl());
        Ticket created = createMinecraftTicketInternal(server, request, externalReplay, unfinished);
        evidence.link(created.getId(), admitted);
        return created;
    }

    private Ticket createMinecraftTicketInternal(Server server, MinecraftCreateTicketRequest request, Optional<String> externalReplay,
                                                 boolean unfinished) {
        TicketCategory ticketCategory = TicketCategory.fromRequest(request.type());
        TicketCategories.requireOpenableAsTicket(ticketCategory);
        MinecraftTicketAuthor author = MinecraftTicketAuthor.of(request, ticketCategory, unfinished);
        Instant now = clock.instant();

        List<Ticket.ChatMessage> chatMessages = new ArrayList<>();
        if (!unfinished && request.chatMessages() != null && !request.chatMessages().isEmpty()) {
            for (String message : request.chatMessages()) {
                if (message == null || message.isBlank()) {
                    continue;
                }
                chatMessages.add(parseChatMessage(message, now));
            }
        }

        Map<String, Object> ticketData = new HashMap<>();
        if (request.createdServer() != null && !request.createdServer().isBlank()) {
            ticketData.put(Ticket.CREATED_SERVER, request.createdServer());
        }
        if (request.automatedSource() != null) {
            ticketData.put(Ticket.AUTOMATED_SOURCE, request.automatedSource());
        }

        Ticket ticket = Ticket.builder()
            .type(ticketCategory)
            .subject(request.subject())
            .status(unfinished ? TicketStatus.UNFINISHED : TicketStatus.OPEN)
            .appealWorkflowStatus(ticketCategory.isAppeal() ? AppealWorkflowStatus.OPEN : null)
            .creatorUuid(author.playerUuid())
            .creatorName(author.name())
            .reportedPlayer(request.reportedPlayerName())
            .reportedPlayerUuid(UuidUtils.normalizeIfPresent(request.reportedPlayerUuid()))
            .tags(request.tags() != null ? new ArrayList<>(request.tags()) : new ArrayList<>())
            .replies(new ArrayList<>())
            .notes(new ArrayList<>(externalReplay.map(link -> TicketMessages.externalReplayNote(link, now)).stream().toList()))
            .chatMessages(unfinished ? null : chatMessages)
            .data(ticketData.isEmpty() ? null : ticketData)
            .priority(TicketPriority.resolveOrDefault(request.priority()))
            .locked(false)
            .created(now)
            .updatedAt(now)
            .build();

        if (!unfinished && request.description() != null && !request.description().isBlank()) {
            TicketReply initialReply = TicketReply.builder()
                .id(EntityIds.next())
                .content(request.description())
                .name(author.replyName())
                .creatorIdentifier(author.playerUuid())
                .staff(false)
                .type("user")
                .created(now)
                .build();
            ticket.getReplies().add(initialReply);
        }

        Ticket created = ticketInserter.insertNew(server, ticketCategory.getTicketPrefix(), ticket);
        if (!unfinished) {
            openedAnnouncer.opened(server, created);
            announceReport(created);
        }
        return created;
    }

    private void announceReport(Ticket created) {
        if (created.getType().isReport()) {
            String ticketId = created.getId();
            unitOfWork.afterCommit(() -> events.publishEvent(new ReportTicketCreated(ticketId)));
        }
    }

    @Nullable
    public String publicUrl(@Nullable Ticket ticket) {
        return ticket == null ? null : ticketPublicLinks.of(ticket);
    }

    public List<ListedTicket> getMinecraftTickets(Server server, @Nullable String status, @Nullable String type, int limit) {
        return ticketRepository.findMinecraftTickets(requestedStatus(status), type, limit);
    }

    @Nullable
    private static TicketStatus requestedStatus(@Nullable String status) {
        if (status == null || status.isBlank() || STATUS_FILTER_ALL.equalsIgnoreCase(status)) {
            return null;
        }
        return TicketStatus.fromRequest(status);
    }

    public Optional<Ticket> getMinecraftTicket(Server server, String ticketId) {
        return ticketRepository.findById(ticketId);
    }

    public List<Ticket> getMinecraftTicketsByCreator(Server server, String creatorUuid, int limit) {
        return visibility.visibleToPlayer(ticketRepository.findRecentByCreator(UuidUtils.normalize(creatorUuid), limit));
    }

    public MinecraftTicketClaimResult claimMinecraftTicket(Server server, String ticketId, MinecraftClaimTicketRequest request) {
        return unitOfWork.write(() -> claim(server, ticketId, request));
    }

    private MinecraftTicketClaimResult claim(Server server, String ticketId, MinecraftClaimTicketRequest request) {
        Ticket ticket = ticketRepository.findById(ticketId).orElse(null);
        if (ticket == null) {
            return new MinecraftTicketClaimResult(MinecraftTicketClaimStatus.NOT_FOUND, null);
        }

        String claimerUuid = UuidUtils.normalize(request.playerUuid());
        String creatorUuid = ticket.getCreatorUuid();
        boolean linked = creatorUuid != null && !creatorUuid.isBlank();
        if (linked && Objects.equals(UuidUtils.normalizeIfPresent(creatorUuid), claimerUuid)) {
            return new MinecraftTicketClaimResult(MinecraftTicketClaimStatus.SUCCESS, ticket);
        }
        PublicRecordAccessService.AccessResult access = recordAccessService.authorize(server, ticket, request.accessKey());
        if (access.access() != PublicRecordAccessService.Access.GRANTED) {
            return new MinecraftTicketClaimResult(MinecraftTicketClaimStatus.NOT_FOUND, null);
        }
        if (linked) {
            return new MinecraftTicketClaimResult(MinecraftTicketClaimStatus.ALREADY_LINKED, null);
        }

        String id = ticket.getId();
        Instant now = clock.instant();
        ticketRepository.updateHeader(id, ticket.getVersion(), TicketHeaderPatch.builder()
            .updatedAt(now)
            .creatorUuid(claimerUuid)
            .creatorName(request.playerName())
            .build());
        List<String> ownedReplyIds = creatorReplyIds(ticket);
        if (!ownedReplyIds.isEmpty()) {
            ticketRepository.reassignReplies(id, ownedReplyIds, request.playerName(), claimerUuid);
        }
        panelInvalidation.afterCommit(server, id);
        return new MinecraftTicketClaimResult(MinecraftTicketClaimStatus.SUCCESS, ticketRepository.findById(id).orElseThrow());
    }

    private List<String> creatorReplyIds(Ticket ticket) {
        String originalIdentifier = resolveOriginalCreatorIdentifier(ticket);
        String originalName = ticket.getCreatorName();
        return ticket.getReplies().stream()
            .filter(reply -> !reply.isStaff())
            .filter(reply -> {
                String identifier = reply.getCreatorIdentifier();
                return (identifier != null && !identifier.isBlank())
                    ? identifier.equals(originalIdentifier)
                    : (originalName != null && originalName.equals(reply.getName()));
            })
            .map(TicketReply::getId)
            .toList();
    }

    @Nullable
    private String resolveOriginalCreatorIdentifier(Ticket ticket) {
        if (ticket.getData() != null) {
            Object stored = ticket.getData().get(TicketDataKeys.CREATOR_IDENTIFIER);
            if (stored instanceof String identifier && !identifier.isBlank()) {
                return identifier;
            }
        }
        for (TicketReply reply : ticket.getReplies()) {
            if (reply.isStaff()) {
                continue;
            }
            String identifier = reply.getCreatorIdentifier();
            if (identifier != null && !identifier.isBlank()) {
                return identifier;
            }
        }
        return null;
    }

    public List<ListedTicket> getMinecraftTicketsByIds(Server server, List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return ticketRepository.findListedByIds(ids);
    }

    public List<MinecraftReportView> getMinecraftReports(Server server, String status, @Nullable String type, int limit) {
        return toMinecraftReports(ticketRepository.findReports(requestedStatus(status), null, type, limit));
    }

    @Nullable
    private static String firstPlayerVisibleContent(ThreadDigest thread) {
        TicketReply first = thread.firstVisibleReply();
        return first == null ? null : ReplyText.orFileNames(first);
    }

    private List<MinecraftReportView> toMinecraftReports(List<ListedTicket> listed) {
        Map<String, String> replays = ticketPublicLinks.replays(listed.stream().map(ListedTicket::ticket).toList());
        return listed.stream().map(entry -> toMinecraftReport(entry, replays.get(entry.ticket().getId()))).toList();
    }

    private MinecraftReportView toMinecraftReport(ListedTicket listed, @Nullable String replayUrl) {
        Ticket ticket = listed.ticket();
        return new MinecraftReportView(
            ticket.getId(),
            ticket.getType().getId(),
            ticket.getCreatorName(),
            ticket.getCreatorUuid(),
            ticket.getReportedPlayerUuid(),
            ticket.getReportedPlayer(),
            ticket.getSubject(),
            firstPlayerVisibleContent(listed.thread()),
            ticket.getStatus().getId(),
            ticket.getPriority().getId(),
            ticket.getCreated(),
            ticket.getAssignedTo(),
            ticket.getChatMessages(),
            replayUrl
        );
    }

    public List<MinecraftReportView> getMinecraftReportsForPlayer(Server server, String playerUuid, String status, @Nullable String type,
                                                                   int limit) {
        return reportsAgainst(requestedStatus(status), playerUuid, type, limit);
    }

    public List<MinecraftReportView> reportsAgainst(String playerUuid, int limit) {
        return reportsAgainst(null, playerUuid, null, limit);
    }

    private List<MinecraftReportView> reportsAgainst(@Nullable TicketStatus status, String playerUuid, @Nullable String type, int limit) {
        String reportedPlayer = UuidUtils.requireCanonical(playerUuid).toString();
        return toMinecraftReports(ticketRepository.findReports(status, reportedPlayer, type, limit));
    }

    public ReportOperationResult dismissMinecraftReport(Server server, String ticketId, MinecraftIssuer issuer, String dismissedBy,
                                                        @Nullable String reason) {
        issuerAuthorizer.requirePermission(server, issuer, PermissionService.TICKET_CLOSE_ALL);
        PunishmentIssuer closedBy = closer(issuer, dismissedBy);
        return closeReport(server, ticketId, TicketAuthor.of(closedBy),
            "Thank you for submitting this report. After careful review, we have found insufficient evidence to take action at this time.",
            closed -> closureListener.closedWithoutAction(ClosedTicket.of(closed), closedBy),
            (data, now) -> {
                if (reason != null && !reason.isBlank()) {
                    data.put(TicketDataKeys.DISMISS_REASON, reason);
                }
                if (dismissedBy != null) {
                    data.put(TicketDataKeys.DISMISSED_BY, dismissedBy);
                    data.put(TicketDataKeys.DISMISSED_AT, now.toEpochMilli());
                }
            });
    }

    private static PunishmentIssuer closer(MinecraftIssuer issuer, @Nullable String name) {
        String closerName = name != null ? name : "Staff";
        return issuer.isConsole()
            ? new PunishmentIssuer(closerName, null, PunishmentIssuerKind.CONSOLE)
            : PunishmentIssuer.staff(closerName, issuer.staffId());
    }

    private ReportOperationResult closeReport(
        Server server,
        String ticketId,
        TicketAuthor author,
        String closeMessage,
        Consumer<Ticket> onClosed,
        BiConsumer<Map<String, Object>, Instant> applyMetadata
    ) {
        return unitOfWork.write(() -> findReport(ticketId)
            .map(ticket -> {
                Instant now = clock.instant();
                Map<String, Object> metadata = new LinkedHashMap<>();
                applyMetadata.accept(metadata, now);
                TicketReply reply = ticketMessages.staffReply(author, closeMessage, "close", null, now);
                Optional<Ticket> closed = reportCloser.closeLoadedInCallerUnit(server, ticket, reply, metadata);
                closed.ifPresent(onClosed);
                return new ReportOperationResult(ReportOperationStatus.SUCCESS, closed.orElse(ticket));
            })
            .orElseGet(() -> new ReportOperationResult(ReportOperationStatus.NOT_FOUND, null)));
    }

    private Optional<Ticket> findReport(String ticketId) {
        return ticketRepository.findById(ticketId).filter(MinecraftTicketService::isReport);
    }

    private static boolean isReport(Ticket ticket) {
        return ticket.getType().isReport();
    }

    public ReportOperationResult resolveMinecraftReport(
        Server server,
        String ticketId,
        MinecraftIssuer issuer,
        String resolvedBy,
        @Nullable String resolution,
        @Nullable String punishmentId
    ) {
        issuerAuthorizer.requirePermission(server, issuer, PermissionService.TICKET_CLOSE_ALL);
        return closeReport(server, ticketId, TicketAuthor.of(closer(issuer, resolvedBy)),
            "Thank you for creating this report. After careful review, we have accepted this and the reported player has received a punishment.",
            closed -> {
            },
            (data, now) -> {
                if (resolution != null && !resolution.isBlank()) {
                    data.put(TicketDataKeys.RESOLUTION, resolution);
                }
                if (resolvedBy != null) {
                    data.put(TicketDataKeys.RESOLVED_BY, resolvedBy);
                    data.put(TicketDataKeys.RESOLVED_AT, now.toEpochMilli());
                }
                if (punishmentId != null) {
                    data.put(TicketDataKeys.LINKED_PUNISHMENT_ID, punishmentId);
                }
            });
    }

    public MinecraftTicketListItemView toTicketListItem(ListedTicket listed) {
        Ticket ticket = listed.ticket();
        return new MinecraftTicketListItemView(
            ticket.getId(),
            ticket.getType().getId(),
            ticket.getType().getId(),
            ticket.getSubject(),
            ticket.getStatus().getId(),
            ticket.getCreatorName(),
            ticket.getCreatorUuid(),
            ticket.getPriority().getId(),
            ticket.getAssignedTo(),
            ticket.getCreated(),
            ticket.getUpdatedAt(),
            listed.thread().staffResponded(),
            listed.thread().visibleReplies(),
            ticket.isLocked()
        );
    }

    public MinecraftTicketDetailView toTicketDetail(Ticket ticket) {
        List<MinecraftTicketDetailReplyView> replies = new ArrayList<>();
        for (TicketReply reply : ticket.ensureReplies()) {
            replies.add(new MinecraftTicketDetailReplyView(
                reply.getId(),
                ReplyText.orFileNames(reply),
                reply.getName(),
                reply.getCreatorIdentifier(),
                reply.isStaff(),
                reply.getCreated()
            ));
        }

        return new MinecraftTicketDetailView(
            ticket.getId(),
            ticket.getType().getId(),
            ticket.getType().getId(),
            ticket.getSubject(),
            ticket.getStatus().getId(),
            ticket.getCreatorName(),
            ticket.getCreatorUuid(),
            ticket.getPriority().getId(),
            ticket.getAssignedTo(),
            ticket.getCreated(),
            ticket.getUpdatedAt(),
            ticket.isLocked(),
            replies,
            ticket.getChatMessages(),
            ticketPublicLinks.replays(List.of(ticket)).get(ticket.getId())
        );
    }

    public MinecraftTicketLookupView toTicketLookupItem(ListedTicket listed) {
        Ticket ticket = listed.ticket();
        String firstReplyContent = firstPlayerVisibleContent(listed.thread());

        return new MinecraftTicketLookupView(
            ticket.getId(),
            ticket.getType().getId(),
            ticket.getType().getId(),
            ticket.getSubject(),
            ticket.getStatus().getId(),
            ticket.getCreatorName(),
            ticket.getCreatorUuid(),
            ticket.getCreated(),
            firstReplyContent
        );
    }

    public MinecraftPlayerTicketView toPlayerTicketItem(Ticket ticket) {
        return new MinecraftPlayerTicketView(
            ticket.getId(),
            ticket.getType().getId(),
            ticket.getType().getId(),
            ticket.getSubject(),
            ticket.getStatus().getId(),
            ticket.getCreated()
        );
    }

    public enum MinecraftTicketClaimStatus {
        SUCCESS,
        NOT_FOUND,
        ALREADY_LINKED
    }

    public enum ReportOperationStatus {
        SUCCESS,
        NOT_FOUND
    }

    public record MinecraftTicketClaimResult(MinecraftTicketClaimStatus status, @Nullable Ticket ticket) {
        @Nullable
        public String subject() {
            return ticket == null ? null : ticket.getSubject();
        }
    }

    public record ReportOperationResult(ReportOperationStatus status, @Nullable Ticket ticket) {}

    private static Ticket.ChatMessage parseChatMessage(String line, Instant reportTime) {
        Matcher matcher = CHAT_LINE_PATTERN.matcher(line);
        if (matcher.matches()) {
            return Ticket.ChatMessage.builder()
                .content(cappedMessage(matcher.group(3)))
                .timestamp(reconstructTimestamp(matcher.group(1), reportTime))
                .sender(matcher.group(2).trim())
                .build();
        }
        return Ticket.ChatMessage.builder()
            .content(cappedMessage(line))
            .timestamp(reportTime)
            .build();
    }

    private static String cappedMessage(String message) {
        return CappedText.of(message, RequestValidationLimits.CHAT_LOG_MESSAGE_MAX_LENGTH);
    }

    static Instant reconstructTimestamp(@Nullable String timeOfDay, Instant reportTime) {
        if (timeOfDay == null) {
            return reportTime;
        }
        try {
            LocalTime messageTime = LocalTime.parse(timeOfDay, CHAT_TIME_FORMAT);
            OffsetDateTime report = reportTime.atOffset(ZoneOffset.UTC);
            OffsetDateTime candidate = report.with(messageTime);
            if (candidate.isAfter(report.plus(HALF_DAY))) {
                return candidate.minusDays(1).toInstant();
            }
            if (candidate.isBefore(report.minus(HALF_DAY))) {
                return candidate.plusDays(1).toInstant();
            }
            return candidate.toInstant();
        } catch (DateTimeParseException e) {
            return reportTime;
        }
    }
}
