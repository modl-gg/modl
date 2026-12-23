package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.media.upload.MediaFileCheck;
import gg.modl.backend.media.upload.MediaFileValidator;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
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
            return MediaFileCheck.invalid("the clip is of a player exempt from voice capture");
        }
        return MediaFileCheck.valid(new ValidatedVoiceClip(VoiceArchives.sha256(data), manifest.getDurationMs(),
            manifest.getFormatVersion(), VoiceArchives.speakersOf(manifest), names.namesOf(List.of(targetUuid)).get(targetUuid)));
    }
}
