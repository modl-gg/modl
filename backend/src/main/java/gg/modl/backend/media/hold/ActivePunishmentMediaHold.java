package gg.modl.backend.media.hold;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.player.repository.PunishmentRepository;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ActivePunishmentMediaHold implements MediaHold {
    private final TicketMediaRepository ticketMedia;
    private final PunishmentRepository punishmentRepository;
    private final Clock clock;

    @Override
    public Set<String> held(Server server, MediaKind kind, List<String> mediaIds) {
        Map<String, Set<String>> ticketIdsByMediaId = ticketMedia.ticketIdsByMediaId(kind, mediaIds);
        if (ticketIdsByMediaId.isEmpty()) {
            return Set.of();
        }
        Set<String> ticketIds = ticketIdsByMediaId.values().stream().flatMap(Collection::stream).collect(Collectors.toSet());
        Set<String> heldTickets = punishmentRepository.findTicketIdsHeldByActiveOrUnstarted(ticketIds, clock.instant());
        return ticketIdsByMediaId.entrySet().stream()
            .filter(entry -> entry.getValue().stream().anyMatch(heldTickets::contains))
            .map(Map.Entry::getKey)
            .collect(Collectors.toSet());
    }
}
