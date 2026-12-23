package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.VoiceClipManifest;
import org.jspecify.annotations.Nullable;

final class ComposedClip {
    private final @Nullable VoiceClipManifest manifest;
    private final byte[] archive;

    ComposedClip(@Nullable VoiceClipManifest manifest, byte[] archive) {
        this.manifest = manifest;
        this.archive = archive;
    }

    static ComposedClip tooLarge() {
        return new ComposedClip(null, new byte[0]);
    }

    @Nullable VoiceClipManifest manifest() {
        return manifest;
    }

    byte[] archive() {
        return archive;
    }
}
