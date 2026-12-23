package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.voice.format.VoiceClipLayout;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Logger;

final class ClipPlan {
    static final int SERIALS_PER_SPEAKER = 2;

    private final Builder builder;
    private final VoiceClipManifest manifest;
    private final VoiceClipLayout layout;
    private final List<PlannedTrack> tracks;

    private ClipPlan(Builder builder, VoiceClipManifest manifest, VoiceClipLayout layout, List<PlannedTrack> tracks) {
        this.builder = builder;
        this.manifest = manifest;
        this.layout = layout;
        this.tracks = Collections.unmodifiableList(new ArrayList<>(tracks));
    }

    static VoiceClipLayout layout(VoiceClipManifest manifest, List<PlannedTrack> tracks) {
        int[] sizes = new int[tracks.size()];
        long[] crcs = new long[tracks.size()];
        for (int i = 0; i < tracks.size(); i++) {
            sizes[i] = tracks.get(i).size;
            crcs[i] = tracks.get(i).crc;
        }
        return VoiceClipLayout.of(manifest, sizes, crcs);
    }

    VoiceClipManifest manifest() {
        return manifest;
    }

    long archiveBytes() {
        return layout.size();
    }

    byte[] write() throws IOException {
        byte[] archive = layout.allocate();
        int index = 0;
        while (index < tracks.size()) {
            PlannedTrack first = tracks.get(index);
            int end = index;
            while (end < tracks.size() && tracks.get(end).track.selected() == first.track.selected()) end++;
            writeSpeaker(archive, index, end);
            index = end;
        }
        return archive;
    }

    private void writeSpeaker(byte[] archive, int from, int to) throws IOException {
        PlannedTrack first = tracks.get(from);
        ArraySlice[] slices = new ArraySlice[2];
        for (int i = from; i < to; i++) {
            int channels = tracks.get(i).track.channels();
            slices[channels - 1] = new ArraySlice(archive, layout.trackOffset(i), layout.trackSize(i));
        }
        builder.build(first.track.selected(), first.serial, channels -> {
            ArraySlice slice = slices[channels - 1];
            if (slice == null) throw new IOException("A track appeared that was not measured");
            return slice;
        });
        for (int i = from; i < to; i++) {
            ArraySlice slice = slices[tracks.get(i).track.channels() - 1];
            if (slice == null || !slice.matches(layout.trackCrc(i))) throw new IOException("A track changed between measuring and writing");
        }
    }

    static final class PlannedTrack {
        private final ComposedTrack track;
        private final int serial;
        private final int size;
        private final long crc;

        private PlannedTrack(ComposedTrack track, int serial, int size, long crc) {
            this.track = track;
            this.serial = serial;
            this.size = size;
            this.crc = crc;
        }

        ComposedTrack track() {
            return track;
        }

        SelectedTrack selected() {
            return track.selected();
        }
    }

    static final class Builder {
        private final long fromMs;
        private final long toMs;
        private final int durationMs;
        private final int maxPacketBytes;
        private final @Nullable PacketDecryptor decryptor;
        private final Logger logger;

        Builder(long fromMs, long toMs, int durationMs, int maxPacketBytes, @Nullable PacketDecryptor decryptor, Logger logger) {
            this.fromMs = fromMs;
            this.toMs = toMs;
            this.durationMs = durationMs;
            this.maxPacketBytes = maxPacketBytes;
            this.decryptor = decryptor;
            this.logger = logger;
        }

        List<PlannedTrack> measure(SelectedTrack selected, int serial) throws IOException {
            TrackMeasure[] measures = new TrackMeasure[2];
            List<ComposedTrack> built = build(selected, serial, channels -> {
                TrackMeasure measure = new TrackMeasure();
                measures[channels - 1] = measure;
                return measure;
            });
            List<PlannedTrack> planned = new ArrayList<>(built.size());
            for (ComposedTrack track : built) {
                TrackMeasure measure = measures[track.channels() - 1];
                if (measure == null) throw new IOException("A track was built without being measured");
                if (measure.size() > Integer.MAX_VALUE) throw new IOException("A track is too large");
                planned.add(new PlannedTrack(track, serial, (int) measure.size(), measure.crc()));
            }
            return planned;
        }

        ClipPlan build(VoiceClipManifest manifest, VoiceClipLayout layout, List<PlannedTrack> tracks) {
            return new ClipPlan(this, manifest, layout, tracks);
        }

        private List<ComposedTrack> build(SelectedTrack selected, int serial, TrackOutputs outputs) throws IOException {
            return TrackBuilder.build(selected, fromMs, toMs, durationMs, maxPacketBytes, serial, decryptor, logger, outputs);
        }
    }
}
