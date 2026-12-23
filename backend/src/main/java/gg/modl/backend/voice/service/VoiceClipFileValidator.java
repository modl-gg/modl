package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.media.upload.MediaFileCheck;
import gg.modl.backend.media.upload.MediaFileValidator;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.backend.voice.settings.VoiceChatSettingsStore;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.voice.format.ScannedVoiceClip;
import gg.modl.voice.format.VoiceFormatException;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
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
        if (!UuidUtils.normalize(manifest.getTargetUuid()).equals(UuidUtils.normalize(upload.targetUuid()))) {
            return MediaFileCheck.invalid("the clip is of another player");
        }
        String targetUuid = UuidUtils.normalize(upload.targetUuid());
        if (exemptions.exempt(targetUuid)) {
            return MediaFileCheck.targetExempt();
        }
        List<VoiceClipSpeaker> speakers = VoiceArchives.speakersOf(manifest);
        if (contextSpeakers(speakers) > voiceChat.versioned().data().maxContextSpeakers()) {
            return MediaFileCheck.invalid("the clip holds more other speakers than the context speaker limit");
        }
        return MediaFileCheck.valid(new ValidatedVoiceClip(VoiceArchives.sha256(data), manifest.getDurationMs(),
            manifest.getFormatVersion(), speakers, names.namesOf(List.of(targetUuid)).get(targetUuid)));
    }

    private static long contextSpeakers(List<VoiceClipSpeaker> speakers) {
        return speakers.stream()
            .filter(speaker -> speaker.role() == VoiceSpeakerRole.CONTEXT)
            .map(VoiceClipSpeaker::speakerUuid)
            .distinct()
            .count();
    }
}
