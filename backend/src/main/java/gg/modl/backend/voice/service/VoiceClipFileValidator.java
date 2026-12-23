package gg.modl.backend.voice.service;

import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.media.upload.MediaFileCheck;
import gg.modl.backend.media.upload.MediaFileValidator;
import gg.modl.backend.voice.data.ValidatedVoiceClip;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.data.VoiceSpeakerRole;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.voice.format.ScannedVoiceClip;
import gg.modl.voice.format.VoiceFormatException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class VoiceClipFileValidator implements MediaFileValidator<VoiceClip, ValidatedVoiceClip> {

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
        List<VoiceClipSpeaker> speakers = new ArrayList<>();
        for (int index = 0; index < manifest.getTracksCount(); index++) {
            VoiceTrack track = manifest.getTracks(index);
            speakers.add(new VoiceClipSpeaker(index, UuidUtils.normalize(track.getSpeakerUuid()), roleOf(track),
                Math.toIntExact(Math.min(Integer.MAX_VALUE, Integer.toUnsignedLong(track.getSpeechMs())))));
        }
        return MediaFileCheck.valid(new ValidatedVoiceClip(VoiceArchives.sha256(data), manifest.getDurationMs(),
            manifest.getFormatVersion(), speakers));
    }

    private static VoiceSpeakerRole roleOf(VoiceTrack track) {
        return switch (track.getRole()) {
            case VOICE_TRACK_ROLE_TARGET -> VoiceSpeakerRole.TARGET;
            case VOICE_TRACK_ROLE_REPORTER -> VoiceSpeakerRole.REPORTER;
            case VOICE_TRACK_ROLE_CONTEXT, VOICE_TRACK_ROLE_UNSPECIFIED, UNRECOGNIZED -> VoiceSpeakerRole.CONTEXT;
        };
    }
}
