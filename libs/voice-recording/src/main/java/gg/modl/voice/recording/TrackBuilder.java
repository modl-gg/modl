package gg.modl.voice.recording;

import gg.modl.voice.format.OggOpusTrackWriter;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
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
    private final Channel[] channels = new Channel[2];
    private int undecryptable;

    private TrackBuilder(SelectedTrack selected, long fromMs, int durationMs, int maxPacketBytes, int firstSerial,
                         @Nullable PacketDecryptor decryptor, Logger logger) {
        this.selected = selected;
        this.fromMs = fromMs;
        this.durationMs = durationMs;
        this.maxPacketBytes = maxPacketBytes;
        this.firstSerial = firstSerial;
        this.decryptor = decryptor;
        this.logger = logger;
    }

    static List<ComposedTrack> build(SelectedTrack selected, long fromMs, long toMs, int durationMs, int maxPacketBytes, int firstSerial,
                                     @Nullable PacketDecryptor decryptor, Logger logger) throws IOException {
        TrackBuilder builder = new TrackBuilder(selected, fromMs, durationMs, maxPacketBytes, firstSerial, decryptor, logger);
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
        if (!Intervals.contains(selected.included(), arrivalMs)) return;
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
        int channelCount = VoicePacketFlags.has(flags, VoicePacketFlags.STEREO) ? 2 : 1;
        try {
            channel(channelCount).packet(arrivalMs, source, sourceOffset, sourceLength);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Channel channel(int count) throws IOException {
        Channel channel = channels[count - 1];
        if (channel == null) {
            channel = new Channel(count, new ByteArrayOutputStream());
            channel.writer = new OggOpusTrackWriter(channel.out, firstSerial + count - 1, count, durationMs, maxPacketBytes);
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
            tracks.add(new ComposedTrack(selected, channel.count, channel.out.toByteArray(), timing.packets(), first, last));
        }
        return tracks;
    }

    private final class Channel {
        private final int count;
        private final ByteArrayOutputStream out;
        private @Nullable OggOpusTrackWriter writer;
        private long firstMs = -1;
        private long lastMs = -1;

        private Channel(int count, ByteArrayOutputStream out) {
            this.count = count;
            this.out = out;
        }

        private void packet(long arrivalMs, byte[] data, int offset, int length) throws IOException {
            OggOpusTrackWriter current = writer;
            if (current == null || !current.packet(arrivalMs - fromMs, data, offset, length)) return;
            if (firstMs < 0) firstMs = arrivalMs;
            lastMs = arrivalMs;
        }
    }
}
