package gg.modl.backend.replay.share;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.StoredMediaFile;
import gg.modl.backend.media.share.CreatedMediaShare;
import gg.modl.backend.media.share.MediaShare;
import gg.modl.backend.media.share.MediaShareExpiry;
import gg.modl.backend.media.share.MediaShareService;
import gg.modl.backend.replay.repository.ReplayRepository;
import gg.modl.backend.replay.service.ReplayService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.GeneralSettingsService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReplayShareService {
    public static final String REPLAY_NOT_FOUND = "REPLAY_NOT_FOUND";
    public static final String SHARE_NOT_FOUND = "REPLAY_SHARE_NOT_FOUND";

    private final ReplayRepository replays;
    private final ReplayService replayService;
    private final GeneralSettingsService generalSettings;
    private final MediaShareService mediaShares;

    public CreatedMediaShare create(Server server, @Nullable String actorEmail, String replayId, MediaShareExpiry expiry) {
        return mediaShares.create(server, actorEmail, MediaKind.REPLAY, replayId, expiry, ReplayShareService::notFound);
    }

    public Set<MediaShareExpiry> expiries() {
        return mediaShares.expiries(MediaKind.REPLAY);
    }

    public List<MediaShare> list(String replayId) {
        return mediaShares.list(MediaKind.REPLAY, replayId, ReplayShareService::notFound);
    }

    public List<MediaShare> revoke(Server server, @Nullable String actorEmail, String replayId, String shareId) {
        return mediaShares.revoke(server, actorEmail, MediaKind.REPLAY, replayId, shareId, ReplayShareService::notFound);
    }

    public Optional<SharedReplay> open(Server server, String token, String clientNetwork) {
        return mediaShares.open(MediaKind.REPLAY, token, clientNetwork)
            .flatMap(share -> replays.findById(share.mediaId()))
            .map(replay -> new SharedReplay(replay, serverName(server), RESTMappingV1.PUBLIC_SHARED_REPLAYS + "/" + token + "/file"));
    }

    public Optional<StoredMediaFile> openFile(String token) {
        return mediaShares.openFile(MediaKind.REPLAY, token).flatMap(share -> replayService.completedFile(share.mediaId()));
    }

    private String serverName(Server server) {
        String name = generalSettings.getGeneralSettings(server).getServerDisplayName();
        return name == null ? "" : name;
    }

    private static RuntimeException notFound() {
        return new ResourceNotFoundException("Replay not found", REPLAY_NOT_FOUND);
    }
}
