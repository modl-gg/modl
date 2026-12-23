package gg.modl.backend.voice.service;

import gg.modl.backend.server.data.Server;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.service.VoiceClipRewriter.Marks;
import gg.modl.backend.voice.service.VoiceClipRewriter.Outcome;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class HeldClipMinimizer {
    private final VoiceClipRewriter rewriter;
    private final Clock clock;

    public boolean minimize(Server server, VoiceClip clip) {
        if (clip.completedStorageKey().isEmpty() || clip.minimized() || clip.preserved() || clip.trackCount() <= 1) {
            return false;
        }
        return rewriter.rewrite(server, clip, archive -> Optional.of(VoiceArchives.targetOnly(archive)), Marks.minimized(clock.instant()))
            == Outcome.REWRITTEN;
    }
}
