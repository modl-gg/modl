package gg.modl.backend.voice.service;

import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.voice.format.ArchiveEntry;
import gg.modl.voice.format.ScannedVoiceClip;
import gg.modl.voice.format.VoiceClipArchiveWriter;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceFormatException;
import gg.modl.voice.format.VoiceLimits;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import gg.modl.backend.infrastructure.util.DigestUtils;

public final class VoiceArchives {
    private VoiceArchives() {
    }

    public static Optional<byte[]> readBounded(InputStream file, long size) throws IOException {
        if (size <= 0 || size > VoiceLimits.MAX_COMPRESSED_BYTES) {
            return Optional.empty();
        }
        byte[] data = file.readNBytes(Math.toIntExact(size) + 1);
        return data.length == size ? Optional.of(data) : Optional.empty();
    }

    public static String sha256(byte[] data) {
        return DigestUtils.sha256Hex(data);
    }

    public static TargetOnly targetOnly(byte[] archive) throws IOException {
        ScannedVoiceClip scanned = VoiceClipScan.scan(archive);
        VoiceClipManifest manifest = scanned.manifest();
        ArchiveEntry target = scanned.track(0);
        byte[] track = Arrays.copyOfRange(archive, target.dataOffset(), target.dataOffset() + target.size());
        VoiceClipManifest reduced = manifest.toBuilder()
            .clearTracks()
            .addTracks(manifest.getTracks(0))
            .clearAudience()
            .clearMutedAttempts()
            .build();
        ByteArrayOutputStream out = new ByteArrayOutputStream(track.length + 1024);
        VoiceClipArchiveWriter.write(out, reduced, List.of(track));
        byte[] rewritten = out.toByteArray();
        VoiceClipScan.scan(rewritten);
        return new TargetOnly(rewritten, reduced.getDurationMs());
    }

    public static ScannedVoiceClip scan(byte[] archive) throws VoiceFormatException {
        return VoiceClipScan.scan(archive);
    }

    public static final class TargetOnly {
        private final byte[] archive;
        private final int durationMs;

        TargetOnly(byte[] archive, int durationMs) {
            this.archive = archive.clone();
            this.durationMs = durationMs;
        }

        public byte[] archive() {
            return archive.clone();
        }

        public int durationMs() {
            return durationMs;
        }

        public String sha256() {
            return VoiceArchives.sha256(archive);
        }
    }
}
