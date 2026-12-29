package gg.modl.backend.ticket.media;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.attach.MediaAttachRule;
import gg.modl.backend.media.attach.MemberScope;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TicketEvidenceService {
    public static final String TICKET_NOT_FOUND = "TICKET_NOT_FOUND";

    private final TicketRepository tickets;
    private final TicketMediaRepository ticketMedia;
    private final MediaAttachRule attachRule;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final TicketPanelInvalidation panelInvalidation;

    public List<MediaRef> attach(Server server, String ticketId, List<MediaRef> media, Optional<MinecraftCredential> member) {
        return unitOfWork.write(() -> {
            Ticket ticket = tickets.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket not found", TICKET_NOT_FOUND));
            if (member.isPresent() && ticket.isClosed()) {
                return List.<MediaRef>of();
            }
            List<MediaRef> admitted = admitted(ticket.getReportedPlayerUuid(), media,
                member.map(credential -> new MemberScope(credential, filedBy(ticket, credential))));
            linkAndInvalidate(server, ticket, admitted);
            if (!admitted.isEmpty() && ticket.getType().isReport()) {
                List<MediaKind> kinds = admitted.stream().map(MediaRef::kind).distinct().toList();
                unitOfWork.afterCommit(() -> events.publishEvent(new TicketMediaAttached(ticket.getId(), kinds)));
            }
            return admitted;
        });
    }

    public boolean reportsPlayer(String ticketId, String playerUuid) {
        Ticket ticket = unitOfWork.read(() -> tickets.findById(ticketId))
            .orElseThrow(() -> new ResourceNotFoundException("Ticket not found", TICKET_NOT_FOUND));
        return playerUuid.equalsIgnoreCase(ticket.getReportedPlayerUuid());
    }

    public void linkRequestedCapture(Server server, String ticketId, MediaRef media) {
        unitOfWork.write(() -> tickets.findById(ticketId).ifPresent(ticket -> linkAndInvalidate(server, ticket,
            admitted(ticket.getReportedPlayerUuid(), List.of(media), Optional.empty()))));
    }

    private void linkAndInvalidate(Server server, Ticket ticket, List<MediaRef> admitted) {
        link(ticket.getId(), admitted);
        if (!admitted.isEmpty()) {
            panelInvalidation.afterCommit(server, ticket.getId());
        }
    }

    private static boolean filedBy(Ticket ticket, MinecraftCredential member) {
        String keyName = member.keyName();
        return keyName != null && ticket.getCreatorUuid() == null && ticket.createdServer().filter(keyName::equals).isPresent();
    }

    public List<MediaRef> admitted(@Nullable String reportedUuid, List<MediaRef> media, Optional<MemberScope> member) {
        List<MediaRef> admitted = new ArrayList<>();
        for (MediaRef ref : media) {
            if (!admitted.contains(ref) && attachRule.admits(ref.kind(), ref.id(), reportedUuid, member)) {
                admitted.add(ref);
            }
        }
        return admitted;
    }

    public boolean knows(MediaRef media) {
        return attachRule.knows(media.kind(), media.id());
    }

    public void link(String ticketId, List<MediaRef> admitted) {
        for (MediaRef ref : admitted) {
            ticketMedia.attach(new TicketMedia(ticketId, ref.kind(), ref.id(), clock.instant()));
        }
    }

    public record MediaRef(MediaKind kind, String id) {
    }
}
