package gg.modl.backend.replay.share;

import static gg.modl.backend.database.jooq.Tables.REPLAYS;

import gg.modl.backend.database.TextLimits;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.share.MediaShareExpiry;
import gg.modl.backend.media.share.ShareableMedia;
import gg.modl.backend.replay.data.ReplayDocument;
import gg.modl.backend.replay.repository.ReplayRepository;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ShareableReplays implements ShareableMedia {
    private static final String UNKNOWN_TARGET = "an unknown player";

    private final ReplayRepository replays;
    private final PublicUrls publicUrls;

    @Override
    public MediaKind kind() {
        return MediaKind.REPLAY;
    }

    @Override
    public Optional<ShareSubject> shareable(String mediaId) {
        if (!TextLimits.canMatch(REPLAYS.ID, mediaId)) {
            return Optional.empty();
        }
        return replays.findById(mediaId)
            .filter(replay -> replay.completedStorageKey().isPresent())
            .map(replay -> new ShareSubject(replay.getId(), "the replay of " + targetOf(replay)));
    }

    @Override
    public Set<MediaShareExpiry> expiries() {
        return EnumSet.allOf(MediaShareExpiry.class);
    }

    @Override
    public String publicUrl(String token) {
        return publicUrls.sharedReplay(token);
    }

    @Override
    public void lockForShare(String mediaId) {
        replays.lockForShare(mediaId);
    }

    private static String targetOf(ReplayDocument replay) {
        String name = replay.getTargetName();
        return name == null || name.isBlank() ? UNKNOWN_TARGET : name;
    }
}
