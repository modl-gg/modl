package gg.modl.backend.ticket.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.attach.MediaAttachRule;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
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

    public List<MediaRef> attach(String ticketId, List<MediaRef> media, Optional<MinecraftCredential> member) {
        return unitOfWork.write(() -> {
            Ticket ticket = tickets.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket not found", TICKET_NOT_FOUND));
            return attachAdmitted(ticket.getId(), ticket.getReportedPlayerUuid(), media, member);
        });
    }

    List<MediaRef> attachAdmitted(String ticketId, @Nullable String reportedUuid, List<MediaRef> media,
                                  Optional<MinecraftCredential> member) {
        List<MediaRef> admitted = admitted(reportedUuid, media, member);
        link(ticketId, admitted);
        return admitted;
    }

    List<MediaRef> admitted(@Nullable String reportedUuid, List<MediaRef> media, Optional<MinecraftCredential> member) {
        List<MediaRef> admitted = new ArrayList<>();
        for (MediaRef ref : media) {
            if (!admitted.contains(ref) && attachRule.admits(ref.kind(), ref.id(), reportedUuid, member)) {
                admitted.add(ref);
            }
        }
        return admitted;
    }

    void link(String ticketId, List<MediaRef> admitted) {
        for (MediaRef ref : admitted) {
            ticketMedia.attach(new TicketMedia(ticketId, ref.kind(), ref.id(), clock.instant()));
        }
    }

    public record MediaRef(MediaKind kind, String id) {
    }
}
