package gg.modl.backend.media.hold;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.share.MediaShareRepository;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OpenShareMediaHold implements MediaHold {
    private final MediaShareRepository shareRepository;
    private final Clock clock;

    @Override
    public Set<String> held(Server server, MediaKind kind, List<String> mediaIds) {
        return shareRepository.findMediaIdsWithOpenShare(kind, mediaIds, clock.instant());
    }
}
