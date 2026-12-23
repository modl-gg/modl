package gg.modl.backend.replay.service;

import static gg.modl.backend.database.jooq.Tables.REPLAYS;

import gg.modl.backend.database.TextLimits;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.MediaStatus;
import gg.modl.backend.media.attach.AttachCandidate;
import gg.modl.backend.media.attach.AttachableMedia;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AttachableReplays implements AttachableMedia {
    private final ReplayRepository replays;

    @Override
    public MediaKind kind() {
        return MediaKind.REPLAY;
    }

    @Override
    public Optional<AttachCandidate> find(String mediaId) {
        if (!TextLimits.canMatch(REPLAYS.ID, mediaId)) {
            return Optional.empty();
        }
        return replays.findById(mediaId).map(AttachableReplays::candidateOf);
    }

    @Override
    public List<AttachCandidate> findAll(Collection<String> mediaIds) {
        return replays.findByIds(mediaIds).stream().map(AttachableReplays::candidateOf).toList();
    }

    private static AttachCandidate candidateOf(ReplayDocument replay) {
        return new AttachCandidate(replay.getId(), MediaStatus.fromId(replay.getStatus()).orElse(MediaStatus.FAILED),
            replay.getTargetUuid(), new AttachCandidate.Unrecorded(), new AttachCandidate.Summary(replay.getTargetName(), 0, 0, replay.getCreatedAt()));
    }
}
