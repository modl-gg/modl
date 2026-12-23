package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.VoiceClipManifest;
import lombok.Value;

import java.nio.file.Path;

@Value
public class CapturedVoiceClip {
    String clipId;
    Path file;
    long sizeBytes;
    String sha256;
    VoiceClipManifest manifest;

    public long durationMs() {
        return manifest.getDurationMs();
    }

    public int trackCount() {
        return manifest.getTracksCount();
    }
}
