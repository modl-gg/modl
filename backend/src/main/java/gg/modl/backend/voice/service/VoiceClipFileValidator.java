package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.media.upload.MediaFileCheck;
import gg.modl.backend.media.upload.MediaFileValidator;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.service.VoiceArchives.RewrittenArchive;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.voice.format.ScannedVoiceClip;
import gg.modl.voice.format.VoiceFormatException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VoiceClipFileValidator implements MediaFileValidator<VoiceClip, ValidatedVoiceClip> {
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
        Set<String> removed = removedSpeakers(speakers);
        String targetName = names.namesOf(List.of(targetUuid)).get(targetUuid);
        Optional<RewrittenArchive> kept = removed.isEmpty() ? Optional.empty() : VoiceArchives.withoutAny(data, removed);
        if (kept.isEmpty()) {
            return MediaFileCheck.valid(new ValidatedVoiceClip(VoiceArchives.sha256(data), manifest.getDurationMs(),
                manifest.getFormatVersion(), speakers, targetName));
        }
        RewrittenArchive rewritten = kept.get();
        return MediaFileCheck.rewritten(new ValidatedVoiceClip(rewritten.sha256(), rewritten.durationMs(), manifest.getFormatVersion(),
            rewritten.speakers(), targetName), rewritten.archive());
    }

    private Set<String> removedSpeakers(List<VoiceClipSpeaker> speakers) {
        Set<String> removed = new HashSet<>(exemptions.exemptAmong(speakers.stream()
            .filter(speaker -> speaker.role() != VoiceSpeakerRole.TARGET)
            .map(VoiceClipSpeaker::speakerUuid)
            .distinct()
            .toList()));
        removed.addAll(quietestBeyondLimit(speakers, removed, voiceChat.versioned().data().maxContextSpeakers()));
        return removed;
    }

    static List<String> quietestBeyondLimit(List<VoiceClipSpeaker> speakers, Set<String> removed, int limit) {
        Map<String, Long> speech = new LinkedHashMap<>();
        for (VoiceClipSpeaker speaker : speakers) {
            if (speaker.role() == VoiceSpeakerRole.CONTEXT && !removed.contains(speaker.speakerUuid())) {
                speech.merge(speaker.speakerUuid(), (long) speaker.speechMs(), Long::sum);
            }
        }
        int excess = speech.size() - limit;
        if (excess <= 0) {
            return List.of();
        }
        return speech.entrySet().stream()
            .sorted(Map.Entry.comparingByValue(Comparator.naturalOrder()))
            .limit(excess)
            .map(Map.Entry::getKey)
            .toList();
    }
}
