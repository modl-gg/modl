package gg.modl.voice.format;

import gg.modl.proto.modl.v1.VoiceClipManifest;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

public final class VoiceClipArchiveWriter {
    private VoiceClipArchiveWriter() {
    }

    public static long write(OutputStream out, VoiceClipManifest manifest, List<byte[]> tracks) throws IOException {
        int[] sizes = new int[tracks.size()];
        long[] crcs = new long[tracks.size()];
        for (int i = 0; i < tracks.size(); i++) {
            sizes[i] = tracks.get(i).length;
            crcs[i] = VoiceClipLayout.crc(tracks.get(i));
        }
        VoiceClipLayout layout = VoiceClipLayout.of(manifest, sizes, crcs);
        byte[] archive = layout.allocate();
        for (int i = 0; i < tracks.size(); i++) System.arraycopy(tracks.get(i), 0, archive, layout.trackOffset(i), sizes[i]);
        out.write(archive);
        return archive.length;
    }

    public static long size(VoiceClipManifest manifest, List<byte[]> tracks) {
        long size = StoredZip.END_BYTES + entryOverhead(VoiceClipFormat.MANIFEST_ENTRY) + manifest.getSerializedSize();
        for (int i = 0; i < tracks.size(); i++) size += entryOverhead(VoiceClipFormat.trackEntry(i)) + tracks.get(i).length;
        return size;
    }

    private static long entryOverhead(String name) {
        return StoredZip.LOCAL_HEADER_BYTES + StoredZip.CENTRAL_HEADER_BYTES + 2L * name.length();
    }
}
