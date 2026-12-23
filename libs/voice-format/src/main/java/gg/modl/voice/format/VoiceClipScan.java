package gg.modl.voice.format;

import com.google.protobuf.CodedInputStream;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoiceTrack;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class VoiceClipScan {
    private static final OggOpusReader.PacketSink IGNORE_PACKETS = (startSample, data, offset, length) -> {
    };

    private VoiceClipScan() {
    }

    public static ScannedVoiceClip scan(byte[] data) throws VoiceFormatException {
        return scan(data, data.length);
    }

    public static ScannedVoiceClip scan(byte[] data, int length) throws VoiceFormatException {
        if (length < 0 || length > data.length) throw new IllegalArgumentException("length outside the data");
        if (length > VoiceLimits.MAX_COMPRESSED_BYTES) throw new VoiceFormatException(VoiceRefusal.ARCHIVE_TOO_LARGE);
        List<ArchiveEntry> entries = StoredZipReader.entries(data, length);
        VoiceClipManifest manifest = manifest(data, entries.get(0));
        ManifestCheck.check(manifest);
        if (entries.size() - 1 != manifest.getTracksCount()) throw new VoiceFormatException(VoiceRefusal.TRACK_COUNT_MISMATCH);
        int maxPacketBytes = VoiceClipFormat.maxPacketBytes(manifest.getVoicePlugin().getKind());
        List<OpusTrackInfo> tracks = new ArrayList<>(manifest.getTracksCount());
        for (int i = 0; i < manifest.getTracksCount(); i++) {
            ArchiveEntry entry = entries.get(i + 1);
            OpusTrackInfo info = OggOpusReader.read(data, entry.dataOffset(), entry.size(), maxPacketBytes, IGNORE_PACKETS);
            checkTrack(manifest, manifest.getTracks(i), info);
            tracks.add(info);
        }
        return new ScannedVoiceClip(manifest, entries, tracks, length);
    }

    public static OpusTrackInfo scanSegment(byte[] data, int offset, int length, int maxPacketBytes) throws VoiceFormatException {
        if (length > VoiceLimits.MAX_SEGMENT_BYTES) throw new VoiceFormatException(VoiceRefusal.ARCHIVE_TOO_LARGE);
        OpusTrackInfo info = OggOpusReader.read(data, offset, length, maxPacketBytes, IGNORE_PACKETS);
        if (info.durationMs() > VoiceLimits.MAX_DURATION_MS) throw new VoiceFormatException(VoiceRefusal.DURATION_TOO_LONG);
        return info;
    }

    private static VoiceClipManifest manifest(byte[] data, ArchiveEntry entry) throws VoiceFormatException {
        if (entry.size() > VoiceLimits.MAX_MANIFEST_BYTES) throw new VoiceFormatException(VoiceRefusal.MANIFEST_TOO_LARGE);
        try {
            return VoiceClipManifest.parseFrom(CodedInputStream.newInstance(data, entry.dataOffset(), entry.size()));
        } catch (IOException e) {
            throw new VoiceFormatException(VoiceRefusal.INVALID_MANIFEST, "the manifest does not parse");
        }
    }

    private static void checkTrack(VoiceClipManifest manifest, VoiceTrack track, OpusTrackInfo info) throws VoiceFormatException {
        if (info.channels() != track.getChannels()) {
            throw new VoiceFormatException(VoiceRefusal.INVALID_OPUS_HEAD, "track " + track.getIndex() + " channel count differs from the manifest");
        }
        if (Math.abs(info.durationMs() - manifest.getDurationMs()) > VoiceClipFormat.DURATION_TOLERANCE_MS) {
            throw new VoiceFormatException(VoiceRefusal.DURATION_MISMATCH, "track " + track.getIndex());
        }
    }
}
