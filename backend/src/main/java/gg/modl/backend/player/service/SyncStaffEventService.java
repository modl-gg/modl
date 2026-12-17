package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import gg.modl.backend.player.dto.response.SimplePunishmentView;
import gg.modl.backend.player.dto.response.StaffNoticeView;
import gg.modl.backend.player.dto.response.SyncPunishmentEntry;
import gg.modl.backend.player.repository.PunishmentRecord;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketReply;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SyncStaffEventService {
    private static final int TICKET_EVENT_LIMIT = 20;
    private static final int PUNISHMENT_EVENT_LIMIT = 50;

    private final TicketRepository ticketRepository;
    private final PunishmentRepository punishmentRepository;
    private final IssuerNameResolver issuerNameResolver;
    private final StaffNotices staffNotices;

    public List<StaffNoticeView> collectStaffEvents(
        Server server,
        Instant lastSync,
        PunishmentTypeLookup types,
        List<SyncPunishmentEntry> recentlyModifiedPunishments
    ) {
        List<StaffNoticeView> notifications = new ArrayList<>();
        collectTicketNotifications(lastSync, notifications);
        collectPunishmentNotifications(server, lastSync, types, notifications);
        collectPardonNotifications(lastSync, recentlyModifiedPunishments, notifications);
        return notifications;
    }

    private void collectTicketNotifications(Instant lastSync, List<StaffNoticeView> notifications) {
        List<Ticket> recentTickets = ticketRepository.findNewestCreatedSince(lastSync, TICKET_EVENT_LIMIT).reversed();
        Map<String, TicketReply> firstReplies = ticketRepository.firstReplies(
            recentTickets.stream().map(Ticket::getId).toList());
        for (Ticket ticket : recentTickets) {
            staffNotices.ticketCreated(ticket, firstReplies.get(ticket.getId())).ifPresent(notifications::add);
        }
    }

    private void collectPunishmentNotifications(Server server, Instant lastSync, PunishmentTypeLookup types,
                                                List<StaffNoticeView> notifications) {
        List<PunishmentRecord> issued = punishmentRepository.findRecent(lastSync, PUNISHMENT_EVENT_LIMIT).reversed();
        if (issued.isEmpty()) {
            return;
        }
        Map<String, String> resolvedIssuers = issuerNameResolver.resolveForPunishments(server,
            issued.stream().map(PunishmentRecord::punishment).toList());
        for (PunishmentRecord found : issued) {
            notifications.add(staffNotices.punishmentIssued(found, types, resolvedIssuers));
        }
    }

    private void collectPardonNotifications(Instant lastSync, List<SyncPunishmentEntry> recentlyModifiedPunishments,
                                            List<StaffNoticeView> notifications) {
        long since = lastSync.toEpochMilli();
        for (SyncPunishmentEntry modified : recentlyModifiedPunishments) {
            for (SimplePunishmentView.Modification modification : modified.punishment().modifications()) {
                Long at = modification.timestamp();
                if (PunishmentModificationType.isPardon(modification.type()) && at != null && at >= since) {
                    notifications.add(staffNotices.punishmentPardoned(modified, modification));
                }
            }
        }
    }
}
