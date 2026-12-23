package gg.modl.backend.ticket.service;

import gg.modl.backend.database.EntityIds;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.email.EmailHTMLTemplate;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.player.data.Player;
import gg.modl.backend.player.data.PlayerNotification;
import gg.modl.backend.player.data.PlayerNotificationType;
import gg.modl.backend.player.repository.PlayerRepository;
import gg.modl.backend.player.service.PlayerNotificationLinks;
import gg.modl.backend.player.service.SyncProtoFactory;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketCategory;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.proto.modl.v1.SyncPlayerNotification;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class TicketNotificationService {
    static final String TICKET_REPLY_TYPE = PlayerNotificationType.TICKET_REPLY.name();
    static final String TICKET_CLOSED_TYPE = PlayerNotificationType.TICKET_CLOSED.name();
    private static final DateTimeFormatter TRANSCRIPT_TIME_FORMAT =
        DateTimeFormatter.ofPattern("EEE MMM dd HH:mm:ss zzz yyyy", Locale.US).withZone(ZoneId.systemDefault());
    private final PlayerRepository playerRepository;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final EmailService emailService;
    private final PublicUrls publicUrls;
    private final TicketPublicLinks ticketPublicLinks;
    private final RealtimeEventPublisher realtimeEventPublisher;
    private final SyncProtoFactory syncProtoFactory;
    private final PlayerNotificationLinks playerNotificationLinks;

    public TicketNotificationService(PlayerRepository playerRepository, UnitOfWork unitOfWork, Clock clock,
                                     EmailService emailService, PublicUrls publicUrls, TicketPublicLinks ticketPublicLinks,
                                     RealtimeEventPublisher realtimeEventPublisher, SyncProtoFactory syncProtoFactory,
                                     PlayerNotificationLinks playerNotificationLinks) {
        this.playerRepository = playerRepository;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
        this.emailService = emailService;
        this.publicUrls = publicUrls;
        this.ticketPublicLinks = ticketPublicLinks;
        this.realtimeEventPublisher = realtimeEventPublisher;
        this.syncProtoFactory = syncProtoFactory;
        this.playerNotificationLinks = playerNotificationLinks;
    }

    @Async
    public void notifyTicketReply(Server server, Ticket ticket, TicketReply reply) {
        if (!reply.isStaff()) {
            return;
        }

        String creatorEmail = getCreatorEmail(ticket);
        String creatorUuid = ticket.getCreatorUuid();

        if (creatorEmail != null && !creatorEmail.isBlank()) {
            sendEmailNotification(server, ticket, reply, creatorEmail);
        }

        if (creatorUuid != null && !creatorUuid.isBlank()) {
            createInGameNotification(server, ticket, reply, creatorUuid);
        }
    }

    private void sendEmailNotification(Server server, Ticket ticket, TicketReply reply, String toEmail) {
        try {
            TicketHeader header = buildHeader(server, ticket);
            String replyAuthor = reply.getName() != null ? reply.getName() : "Staff";
            String replyContent = reply.getContent() != null ? reply.getContent() : "";

            EmailHTMLTemplate.HTMLEmail email = EmailHTMLTemplate.TICKET_REPLY_TEMPLATE.build(
                header.serverName(),
                header.playerName(),
                true,
                header.ticketType(),
                header.ticketId(),
                header.ticketSubject(),
                replyAuthor,
                replyContent,
                header.ticketUrl()
            );

            emailService.send(toEmail, email);
        } catch (Exception exception) {
            log.error("Failed to send the ticket reply email for ticket {}: {}", ticket.getId(), exception.getMessage());
        }
    }

    private String buildTicketUrl(Ticket ticket) {
        return Objects.requireNonNullElseGet(ticketPublicLinks.of(ticket), publicUrls::panel);
    }

    private String resolveTicketLabel(Ticket ticket) {
        TicketCategory category = ticket.getType();
        return category != null ? category.getDisplayName() : TicketCategory.SUPPORT.getDisplayName();
    }

    private void createInGameNotification(Server server, Ticket ticket, TicketReply reply, String playerUuid) {
        try {
            Player player = findPlayer(playerUuid);
            if (player == null) {
                log.debug("Player with UUID {} not found, skipping in-game notification", playerUuid);
                return;
            }

            Map<String, Object> notificationData = buildNotificationData(ticket);
            notificationData.put("replyAuthor", reply.getName());
            PlayerNotification notification = buildNotification(TICKET_REPLY_TYPE, buildNotificationMessage(ticket, reply), notificationData);

            appendNotification(server, player, notification);
        } catch (Exception exception) {
            log.error("Failed to create in-game notification for player {} for ticket {}: {}",
                playerUuid, ticket.getId(), exception.getMessage());
        }
    }

    @Nullable
    private Player findPlayer(String playerUuid) {
        return playerRepository.findByMinecraftUuid(UuidUtils.normalize(playerUuid)).orElse(null);
    }

    private void appendNotification(Server server, Player player, PlayerNotification notification) {
        unitOfWork.write(() -> playerRepository.addNotification(player.getId(), notification));
        SyncPlayerNotification payload = syncProtoFactory.toPlayerNotification(
            playerNotificationLinks.forDelivery(notification, player.getMinecraftUuid().toString()));
        realtimeEventPublisher.pushPlayerNotifications(server, List.of(payload));
    }

    private String buildNotificationMessage(Ticket ticket, TicketReply reply) {
        String replyAuthor = reply.getName() != null ? reply.getName() : "Staff";
        return String.format("%s replied to your ticket #%s", replyAuthor, ticket.getId());
    }

    @Nullable
    private String getCreatorEmail(Ticket ticket) {
        if (ticket.getData() == null) {
            return null;
        }
        Object email = ticket.getData().get(TicketDataKeys.CREATOR_EMAIL);
        if (email == null) {
            return null;
        }

        String normalizedEmail = EmailAddressUtil.normalizeIfValid(email.toString());
        if (normalizedEmail == null) {
            log.warn("Skipping ticket email notification for {} due to an invalid creator email", ticket.getId());
            return null;
        }

        return normalizedEmail;
    }

    @Async
    public void notifyTicketClosed(Server server, Ticket ticket) {
        String creatorEmail = getCreatorEmail(ticket);
        String creatorUuid = ticket.getCreatorUuid();

        if (creatorEmail != null && !creatorEmail.isBlank()) {
            sendTranscriptEmail(server, ticket, creatorEmail);
        }

        if (creatorUuid != null && !creatorUuid.isBlank()) {
            createClosedInGameNotification(server, ticket, creatorUuid);
        }
    }

    private void sendTranscriptEmail(Server server, Ticket ticket, String toEmail) {
        try {
            TicketHeader header = buildHeader(server, ticket);
            List<EmailHTMLTemplate.TranscriptEntry> entries = ticket.ensureReplies().stream()
                .map(TicketNotificationService::transcriptEntry)
                .toList();

            EmailHTMLTemplate.HTMLEmail email = EmailHTMLTemplate.TICKET_TRANSCRIPT_TEMPLATE.build(
                header.serverName(), header.playerName(), header.ticketType(), header.ticketId(), header.ticketSubject(), entries, header.ticketUrl()
            );

            emailService.send(toEmail, email);
        } catch (Exception exception) {
            log.error("Failed to send the ticket transcript email for ticket {}: {}", ticket.getId(), exception.getMessage());
        }
    }

    private void createClosedInGameNotification(Server server, Ticket ticket, String playerUuid) {
        try {
            Player player = findPlayer(playerUuid);
            if (player == null) {
                return;
            }

            PlayerNotification notification = buildNotification(
                TICKET_CLOSED_TYPE,
                String.format("Your ticket #%s has been closed", ticket.getId()),
                buildNotificationData(ticket));

            appendNotification(server, player, notification);
        } catch (Exception exception) {
            log.error("Failed to create in-game closed notification for player {} for ticket {}: {}",
                playerUuid, ticket.getId(), exception.getMessage());
        }
    }

    private static EmailHTMLTemplate.TranscriptEntry transcriptEntry(TicketReply reply) {
        String author = reply.getName() != null ? reply.getName() : (reply.isStaff() ? "Staff" : "Player");
        String date = reply.getCreated() != null ? TRANSCRIPT_TIME_FORMAT.format(reply.getCreated()) : "";
        String content = reply.getContent() != null ? reply.getContent() : "";
        return new EmailHTMLTemplate.TranscriptEntry(author, reply.isStaff(), date, content);
    }

    private TicketHeader buildHeader(Server server, Ticket ticket) {
        String serverName = server.getServerName() != null ? server.getServerName() : "Server";
        String playerName = ticket.getCreatorName() != null ? ticket.getCreatorName() : "Player";
        String ticketSubject = ticket.getSubject() != null ? ticket.getSubject() : "No Subject";
        return new TicketHeader(serverName, playerName, resolveTicketLabel(ticket), ticket.getId(), ticketSubject, buildTicketUrl(ticket));
    }

    private PlayerNotification buildNotification(String type, String message, Map<String, Object> data) {
        return new PlayerNotification(EntityIds.next(), type, message, data, clock.instant());
    }

    private Map<String, Object> buildNotificationData(Ticket ticket) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ticketId", ticket.getId());
        data.put(PlayerNotificationLinks.TICKET_PATH, Objects.requireNonNullElse(ticketPublicLinks.path(ticket), "/"));
        return data;
    }

    private record TicketHeader(
        String serverName,
        String playerName,
        String ticketType,
        String ticketId,
        String ticketSubject,
        String ticketUrl
    ) {
    }
}
