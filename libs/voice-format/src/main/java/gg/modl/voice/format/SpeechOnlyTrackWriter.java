package gg.modl.voice.format;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class SpeechOnlyTrackWriter {
    public static final int JOIN_MS = 300;

    private static final int JOIN_FRAMES = JOIN_MS * VoiceClipFormat.SAMPLES_PER_MS / OpusSilence.FRAME_SAMPLES;

    private SpeechOnlyTrackWriter() {
    }

    public static OffsetTable write(OutputStream out, int serial, OpusTrack track, List<TimeSpan> spans) throws IOException {
        OggOpusStream stream = new OggOpusStream(out, serial, track.channels());
        List<OpusTrack.TimedPacket> packets = track.packets();
        List<long[]> sections = new ArrayList<>();
        int next = 0;
        for (TimeSpan span : merged(spans)) {
            long from = span.startMs() * VoiceClipFormat.SAMPLES_PER_MS;
            long to = span.endMs() * VoiceClipFormat.SAMPLES_PER_MS;
            while (next < packets.size() && packets.get(next).endSample() <= from) next++;
            long requestStart = -1;
            long clipStart = 0;
            while (next < packets.size() && packets.get(next).startSample() < to) {
                OpusTrack.TimedPacket packet = packets.get(next++);
                if (requestStart < 0) {
                    if (!sections.isEmpty()) stream.appendSilence(JOIN_FRAMES);
                    requestStart = stream.granule();
                    clipStart = packet.startSample();
                }
                stream.append(packet.data(), 0, packet.data().length);
            }
            if (requestStart >= 0) sections.add(new long[] {requestStart, clipStart, stream.granule() - requestStart});
        }
        long total = stream.finish();
        long[] requestStarts = new long[sections.size()];
        long[] clipStarts = new long[sections.size()];
        long[] lengths = new long[sections.size()];
        for (int i = 0; i < sections.size(); i++) {
            long[] section = sections.get(i);
            requestStarts[i] = section[0];
            clipStarts[i] = section[1];
            lengths[i] = section[2];
        }
        return new OffsetTable(requestStarts, clipStarts, lengths, total);
    }

    public static List<TimeSpan> merged(List<TimeSpan> spans) {
        List<TimeSpan> sorted = new ArrayList<>(spans);
        sorted.sort(Comparator.comparingLong(TimeSpan::startMs).thenComparingLong(TimeSpan::endMs));
        List<TimeSpan> merged = new ArrayList<>(sorted.size());
        for (TimeSpan span : sorted) {
            int last = merged.size() - 1;
            if (last >= 0 && span.startMs() <= merged.get(last).endMs()) {
                TimeSpan previous = merged.get(last);
                merged.set(last, new TimeSpan(previous.startMs(), Math.max(previous.endMs(), span.endMs())));
            } else {
                merged.add(span);
            }
        }
        return merged;
    }
}
