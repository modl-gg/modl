package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.database.jooq.Tables.VOICE_CLIPS;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.text.StorableText;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.ratelimit.BucketSpec;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.transcription.audio.SpeechSpans;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.service.PlayerPlacements;
import gg.modl.backend.voice.service.VoiceArchives;
import gg.modl.backend.voice.service.VoiceExemptionService;
import gg.modl.proto.modl.v1.VoiceSegmentUpload;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.voice.format.OpusTrackInfo;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipFormat;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceFormatException;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VoiceSegmentIntake {
    static final int BYTES_PER_MINUTE = 8 * 1024 * 1024;
    static final BucketSpec BYTES = new BucketSpec("LIVE_SEGMENT_BYTES", BYTES_PER_MINUTE, Duration.ofMinutes(1));
    static final String BYTES_LIMITED = "LIVE_SEGMENT_BYTES_LIMIT";
    private static final String UNNAMED_SERVER = "unknown";

    private final LiveModerationSettingsStore settings;
    private final WatchedSpeakers speakers;
    private final PlayerPlacements placements;
    private final VoiceExemptionService exemptions;
    private final BucketPool buckets;
    private final SegmentQueue queue;
    private final LiveStats stats;
    private final Clock clock;

    public String accept(MinecraftCredential credential, VoiceSegmentUpload upload) {
        if (!settings.current().voiceMode().processes()) {
            throw LiveModerationFailures.voiceOff();
        }
        requireBytes(credential, upload.getOggOpus().size());
        String speaker = UuidUtils.normalize(upload.getSpeakerUuid());
        if (!speakers.mayBeHeard(speaker) || !placed(credential, speaker) || exemptions.exempt(speaker)) {
            throw VoiceFailures.segmentSpeakerRefused();
        }
        LiveSegment segment = segment(credential, upload, speaker);
        stats.add(LiveStats.Counter.VOICE_SPEECH_MS, segment.speechMs());
        queue.offer(segment);
        return UUID.randomUUID().toString();
    }

    private boolean placed(MinecraftCredential credential, String speakerUuid) {
        if (!credential.isMemberOnly()) {
            return true;
        }
        String keyName = credential.keyName();
        return keyName != null && placements.recentlyPlacedOn(speakerUuid, keyName);
    }

    private void requireBytes(MinecraftCredential credential, int bytes) {
        ConsumptionProbe probe = buckets.resolveBucket(BYTES, credential.keyIdentity()).tryConsumeAndReturnRemaining(Math.max(1, bytes));
        if (!probe.isConsumed()) {
            throw new TooManyRequestsException("At most 8 MB of live voice segments per minute", BYTES_LIMITED,
                Duration.ofNanos(probe.getNanosToWaitForRefill()));
        }
    }

    private LiveSegment segment(MinecraftCredential credential, VoiceSegmentUpload upload, String speakerUuid) {
        if (VoiceArchives.pluginOf(upload.getVoicePlugin().getKind()).isEmpty()) {
            throw VoiceFailures.segmentInvalid();
        }
        byte[] audio = upload.getOggOpus().toByteArray();
        OpusTrackInfo track;
        try {
            track = VoiceClipScan.scanSegment(audio, 0, audio.length, VoiceClipFormat.maxPacketBytes(upload.getVoicePlugin().getKind()));
        } catch (VoiceFormatException invalid) {
            throw VoiceFailures.segmentInvalid();
        }
        if (Math.abs(track.durationMs() - upload.getDurationMs()) > VoiceClipFormat.DURATION_TOLERANCE_MS) {
            throw VoiceFailures.segmentInvalid();
        }
        List<TimeSpan> spans = spansOf(upload);
        Instant now = clock.instant();
        Instant startedAt = Instant.ofEpochMilli(Math.min(upload.getStartedAtMs(), now.toEpochMilli()));
        return new LiveSegment(speakerUuid, serverName(credential, upload), startedAt, upload.getDurationMs(), track, upload.getOggOpus(),
            spans, upload.getVoicePlugin(), upload.getMcVersion(), credential.keyId(), credential.scope(), now);
    }

    private static List<TimeSpan> spansOf(VoiceSegmentUpload upload) {
        List<TimeSpan> spans = new ArrayList<>(upload.getSpansCount());
        for (VoiceSpan span : upload.getSpansList()) {
            long start = Integer.toUnsignedLong(span.getStartMs());
            long end = Integer.toUnsignedLong(span.getEndMs());
            if (end < start || end > upload.getDurationMs()) {
                throw VoiceFailures.segmentInvalid();
            }
            spans.add(new TimeSpan(start, end));
        }
        List<TimeSpan> speech = SpeechSpans.merged(spans);
        if (speech.isEmpty()) {
            throw VoiceFailures.segmentInvalid();
        }
        return speech;
    }

    private static String serverName(MinecraftCredential credential, VoiceSegmentUpload upload) {
        String name = credential.serverName(upload.getServerName());
        return name == null || name.isBlank() ? UNNAMED_SERVER
            : CappedText.of(StorableText.strip(name), TextLimits.limit(VOICE_CLIPS.SERVER_NAME));
    }
}
