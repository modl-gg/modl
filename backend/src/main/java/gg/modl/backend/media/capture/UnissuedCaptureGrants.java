package gg.modl.backend.media.capture;

import gg.modl.backend.media.MediaKind;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class UnissuedCaptureGrants implements CaptureGrants {
    @Override
    public Optional<CaptureGrant> claim(MediaKind kind, String requestId, String serverName, String targetUuid) {
        return Optional.empty();
    }

    @Override
    public void restore(CaptureGrant grant) {
    }
}
