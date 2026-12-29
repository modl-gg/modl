package gg.modl.backend.voice.service;

import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.retention.ExpiringMedia;
import gg.modl.backend.media.retention.MediaCursor;
import gg.modl.backend.media.retention.MediaRetentionSweep;
import gg.modl.backend.retention.service.RetentionTask;
import gg.modl.backend.retention.settings.DataRetentionSettingsService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VoiceRetentionTask implements RetentionTask {
    private final DataRetentionSettingsService retentionSettings;
    private final VoiceClipRepository clips;
    private final MediaRetentionSweep sweep;
    private final HeldClipMinimizer minimizer;

    @Override
    public String subject() {
        return "voice clips";
    }

    @Override
    public long purge(Server server, Instant now) {
        ExpiringClips expiring = new ExpiringClips(clips, minimizer);
        Duration period = Duration.ofDays(retentionSettings.getDataRetentionSettings(server).getVoiceClipDays());
        return sweep.removeUnusable(server, expiring, now) + sweep.removeExpired(server, expiring, now.minus(period));
    }

    private record ExpiringClips(VoiceClipRepository clips, HeldClipMinimizer minimizer) implements ExpiringMedia<VoiceClip> {
        @Override
        public MediaKind kind() {
            return MediaKind.VOICE;
        }

        @Override
        public List<VoiceClip> unusable(Instant cutoff, @Nullable MediaCursor after, int limit) {
            return clips.findUnusable(cutoff, after, limit);
        }

        @Override
        public List<VoiceClip> completed(Instant cutoff, @Nullable MediaCursor after, int limit) {
            return clips.findCompletedBefore(cutoff, after, limit);
        }

        @Override
        public MediaCursor cursorOf(VoiceClip clip) {
            return new MediaCursor(clip.createdAt(), clip.id());
        }

        @Override
        public void retained(Server server, List<VoiceClip> held) {
            minimizer.minimize(server, held);
        }
    }
}
