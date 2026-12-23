package gg.modl.voice.recording;

import gg.modl.voice.format.OggOpusTrackWriter;
import gg.modl.voice.format.VoicePacketFlags;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

final class TrackBuilder implements RecordVisitor {
    private final SelectedTrack selected;
    private final long fromMs;
    private final int durationMs;
    private final int maxPacketBytes;
    private final int firstSerial;
    private final @Nullable PacketDecryptor decryptor;
    private final Logger logger;
    private final TrackOutputs outputs;
    private final Channel[] channels = new Channel[2];
    private int undecryptable;

    private TrackBuilder(SelectedTrack selected, long fromMs, int durationMs, int maxPacketBytes, int firstSerial,
                         @Nullable PacketDecryptor decryptor, Logger logger, TrackOutputs outputs) {
        this.selected = selected;
        this.fromMs = fromMs;
        this.durationMs = durationMs;
        this.maxPacketBytes = maxPacketBytes;
        this.firstSerial = firstSerial;
        this.decryptor = decryptor;
        this.logger = logger;
        this.outputs = outputs;
    }

    static List<ComposedTrack> build(SelectedTrack selected, long fromMs, long toMs, int durationMs, int maxPacketBytes, int firstSerial,
                                     @Nullable PacketDecryptor decryptor, Logger logger, TrackOutputs outputs) throws IOException {
        TrackBuilder builder = new TrackBuilder(selected, fromMs, durationMs, maxPacketBytes, firstSerial, decryptor, logger, outputs);
        RingSnapshot snapshot = selected.speaker().snapshot();
        try {
            if (snapshot != null) snapshot.visit(builder);
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        return builder.finish(toMs);
    }

    @Override
    public void record(long arrivalMs, int flags, byte[] data, int offset, int length) {
        if (!Intervals.containsInSorted(selected.included(), arrivalMs)) return;
        byte[] source = data;
        int sourceOffset = offset;
        int sourceLength = length;
        if (VoicePacketFlags.has(flags, VoicePacketFlags.ENCRYPTED)) {
            PacketDecryptor current = decryptor;
            if (current == null) {
                undecryptable++;
                return;
            }
            try {
                source = current.decrypt(data, offset, length);
            } catch (IOException e) {
                undecryptable++;
                return;
            }
            sourceOffset = 0;
            sourceLength = source.length;
        }
        int channelCount = VoicePacketFlags.channels(flags);
        try {
            channel(channelCount).packet(arrivalMs, flags & ~VoicePacketFlags.ENCRYPTED, source, sourceOffset, sourceLength);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Channel channel(int count) throws IOException {
        Channel channel = channels[count - 1];
        if (channel == null) {
            channel = new Channel(count);
            channel.writer = new OggOpusTrackWriter(outputs.open(count), firstSerial + count - 1, count, durationMs, maxPacketBytes);
            channels[count - 1] = channel;
        }
        return channel;
    }

    private List<ComposedTrack> finish(long toMs) throws IOException {
        if (undecryptable > 0) logger.fine("[voice] " + undecryptable + " packets of " + selected.speaker().name() + " could not be decrypted");
        List<ComposedTrack> tracks = new ArrayList<>(2);
        boolean any = false;
        for (Channel channel : channels) any |= channel != null;
        if (!any) channel(1);
        for (Channel channel : channels) {
            if (channel == null) continue;
            OggOpusTrackWriter writer = channel.writer;
            if (writer == null) continue;
            OggOpusTrackWriter.TrackTiming timing = writer.finish();
            long first = channel.firstMs < 0 ? fromMs : channel.firstMs;
            long last = channel.lastMs < 0 ? fromMs : Math.min(channel.lastMs, toMs);
            tracks.add(new ComposedTrack(selected, channel.count, timing.packets(), first, last,
                    Intervals.intersect(channel.speech.spans(), selected.included())));
        }
        return tracks;
    }

    private final class Channel {
        private final int count;
        private final SpeechSpans speech = new SpeechSpans();
        private @Nullable OggOpusTrackWriter writer;
        private long firstMs = -1;
        private long lastMs = -1;

        private Channel(int count) {
            this.count = count;
        }

        private void packet(long arrivalMs, int flags, byte[] data, int offset, int length) throws IOException {
            OggOpusTrackWriter current = writer;
            if (current == null || !current.packet(arrivalMs - fromMs, data, offset, length)) return;
            speech.record(arrivalMs, flags, data, offset, length);
            if (firstMs < 0) firstMs = arrivalMs;
            lastMs = arrivalMs;
        }
    }
}
