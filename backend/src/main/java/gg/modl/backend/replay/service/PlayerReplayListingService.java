package gg.modl.backend.replay.service;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.dto.PlayerReplayResponse;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.replay.util.ReplayReferenceUtil;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.storage.service.StorageMetadataService;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlayerReplayListingService {
    private static final int MAX_LISTED = 100;
    private static final Comparator<ReplayDocument> NEWEST_FIRST =
        Comparator.comparing(ReplayDocument::getCreatedAt).thenComparing(ReplayDocument::getId).reversed();

    private final ReplayRepository replayRepository;
    private final TicketRepository ticketRepository;
    private final TicketMediaRepository ticketMedia;
    private final StorageMetadataService storageMetadataService;

    public List<PlayerReplayResponse> listPlayerReplays(Server server, String playerUuid) {
        String normalizedPlayerUuid = ReplayReferenceUtil.requireValidUuid(playerUuid);
        List<ReplayDocument> recorded = replayRepository.findByTargetUuid(normalizedPlayerUuid, MAX_LISTED);
        List<ReplayDocument> replays = Stream.concat(recorded.stream(), attachedBeyond(recorded, normalizedPlayerUuid).stream()).toList();
        Set<String> storedFiles = storageMetadataService.existingKeys(server,
            replays.stream().map(ReplayDocument::completedStorageKey).flatMap(Optional::stream).toList());
        return replays.stream()
            .filter(replay -> replay.getStatus() != MediaStatus.COMPLETE
                || replay.completedStorageKey().filter(storedFiles::contains).isPresent())
            .sorted(NEWEST_FIRST)
            .limit(MAX_LISTED)
            .map(PlayerReplayListingService::toResponse)
            .toList();
    }

    private List<ReplayDocument> attachedBeyond(List<ReplayDocument> recorded, String playerUuid) {
        List<String> ticketIds = ticketRepository.findPlayerTicketsWithReplay(playerUuid, MAX_LISTED).stream().map(Ticket::getId).toList();
        Set<String> recordedIds = recorded.stream().map(ReplayDocument::getId).collect(Collectors.toSet());
        Set<String> attachedIds = ticketMedia.listByTickets(ticketIds, EnumSet.of(MediaKind.REPLAY)).values().stream()
            .flatMap(List::stream)
            .map(TicketMedia::mediaId)
            .filter(id -> !recordedIds.contains(id))
            .collect(Collectors.toSet());
        return replayRepository.findByIds(attachedIds);
    }

    private static PlayerReplayResponse toResponse(ReplayDocument replay) {
        return new PlayerReplayResponse(
            replay.getId(),
            replay.getTargetUuid(),
            replay.getTargetName(),
            replay.getMcVersion(),
            replay.getFileSize(),
            replay.getCreatedAt(),
            replay.getStatus(),
            replay.completedStorageKey().map(key -> ReplayService.panelFileUrl(replay.getId())).orElse(null)
        );
    }
}
