package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.media.upload.MediaFileCheck;
import gg.modl.backend.media.upload.MediaFileValidator;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipReason;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.service.VoiceArchives.ReducedArchive;
import gg.modl.backend.voice.service.VoiceArchives.RewrittenArchive;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.voice.format.ContextSpeakers;
import gg.modl.voice.format.ScannedVoiceClip;
import gg.modl.voice.format.VoiceCaptureDeadlines;
import gg.modl.voice.format.VoiceFormatException;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VoiceClipFileValidator implements MediaFileValidator<VoiceClip, ValidatedVoiceClip> {
    static final Duration MAX_UPLOAD_DELAY = Duration.ofMillis(VoiceCaptureDeadlines.HUB_MILLIS);

    private final VoicePlayerNames names;
    private final VoiceExemptionService exemptions;
    private final VoiceChatSettingsStore voiceChat;

    @Override
    public MediaFileCheck<ValidatedVoiceClip> check(VoiceClip upload, InputStream file, long size) throws IOException {
        Optional<byte[]> read = VoiceArchives.readBounded(file, size);
        if (read.isEmpty()) {
            return MediaFileCheck.invalid("the file size is outside the voice clip limits");
        }
        byte[] data = read.get();
        ScannedVoiceClip scanned;
        try {
            scanned = VoiceArchives.scan(data);
        } catch (VoiceFormatException e) {
            return MediaFileCheck.invalid(e.refusal().name());
        }
        VoiceClipManifest manifest = scanned.manifest();
        String targetUuid = UuidUtils.normalize(upload.targetUuid());
        if (!UuidUtils.normalize(manifest.getTargetUuid()).equals(targetUuid)) {
            return MediaFileCheck.invalid("the clip is of another player");
        }
        if (!VoiceArchives.reasonOf(manifest.getReason()).equals(Optional.of(upload.reason()))) {
            return MediaFileCheck.invalid("the clip reason differs from its upload");
        }
        if (exemptions.exempt(targetUuid)) {
            return MediaFileCheck.targetExempt();
        }
        List<VoiceClipSpeaker> speakers = VoiceArchives.speakersOf(manifest);
        Set<String> removed = removedSpeakers(manifest, speakers, upload.reason());
        Instant startedAt = plausibleStart(upload, manifest);
        String targetName = names.namesOf(List.of(targetUuid)).get(targetUuid);
        Optional<ReducedArchive> kept = removed.isEmpty() ? Optional.empty() : VoiceArchives.withoutAny(data, removed);
        if (kept.isEmpty()) {
            return MediaFileCheck.valid(new ValidatedVoiceClip(VoiceArchives.sha256(data), startedAt, manifest.getDurationMs(),
                manifest.getFormatVersion(), speakers, targetName));
        }
        RewrittenArchive rewritten = kept.get().archive();
        return MediaFileCheck.rewritten(new ValidatedVoiceClip(rewritten.sha256(), startedAt, rewritten.durationMs(),
            manifest.getFormatVersion(), rewritten.speakers(), targetName), rewritten.size(), rewritten::open);
    }

    private static Instant plausibleStart(VoiceClip upload, VoiceClipManifest manifest) {
        Instant latest = upload.latestStart(manifest.getDurationMs());
        long claimed = manifest.getClipStartedAtMs();
        boolean plausible = claimed <= latest.toEpochMilli() && claimed >= latest.minus(MAX_UPLOAD_DELAY).toEpochMilli();
        return plausible ? Instant.ofEpochMilli(claimed) : latest;
    }

    private Set<String> removedSpeakers(VoiceClipManifest manifest, List<VoiceClipSpeaker> speakers, VoiceClipReason reason) {
        Set<String> removed = new HashSet<>(exemptions.exemptAmong(speakers.stream()
            .filter(speaker -> speaker.role() != VoiceSpeakerRole.TARGET)
            .map(VoiceClipSpeaker::speakerUuid)
            .distinct()
            .toList()));
        removed.addAll(ContextSpeakers.quietestBeyond(manifest, removed, voiceChat.versioned().data().contextSpeakerLimit(reason)));
        return removed;
    }
}
