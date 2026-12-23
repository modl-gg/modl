package gg.modl.voice.format;

import gg.modl.proto.modl.v1.VoiceClipManifest;

import java.util.Collections;
import java.util.List;

public final class ScannedVoiceClip {
    private final VoiceClipManifest manifest;
    private final List<ArchiveEntry> entries;
    private final List<OpusTrackInfo> tracks;
    private final long sizeBytes;

    ScannedVoiceClip(VoiceClipManifest manifest, List<ArchiveEntry> entries, List<OpusTrackInfo> tracks, long sizeBytes) {
        this.manifest = manifest;
        this.entries = Collections.unmodifiableList(entries);
        this.tracks = Collections.unmodifiableList(tracks);
        this.sizeBytes = sizeBytes;
    }

    public VoiceClipManifest manifest() {
        return manifest;
    }

    public List<ArchiveEntry> entries() {
        return entries;
    }

    public ArchiveEntry track(int index) {
        return entries.get(index + 1);
    }

    public List<OpusTrackInfo> tracks() {
        return tracks;
    }

    public long sizeBytes() {
        return sizeBytes;
    }
}
