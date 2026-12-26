package gg.modl.voice.recording;

import gg.modl.voice.format.OggOpusTrackWriter;
import gg.modl.voice.format.OpusPacket;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipFormat;
import gg.modl.voice.format.VoiceFormatException;
import gg.modl.voice.format.VoicePacketFlags;

import java.util.ArrayList;
import java.util.List;

final class SpeechSpans implements RecordVisitor {
    static final long MERGE_GAP_MS = 200L;
    static final long ASSUMED_PACKET_MS = 20L;

    private final long lowerBoundMs;
    private final List<TimeSpan> spans = new ArrayList<>();
    private final List<TimeSpan> whispered = new ArrayList<>();
    private long start = -1;
    private long end = -1;
    private long earliestStart;
    private long speechMs;
    private boolean whisper;

    SpeechSpans(long lowerBoundMs) {
        this.lowerBoundMs = lowerBoundMs;
    }

    @Override
    public void record(long arrivalMs, int flags, byte[] data, int offset, int length) {
        long packetMs = packetMs(flags, data, offset, length);
        long packetEnd = arrivalMs + packetMs;
        boolean packetWhisper = VoicePacketFlags.has(flags, VoicePacketFlags.WHISPER);
        if (start >= 0 && arrivalMs - end <= MERGE_GAP_MS && packetWhisper == whisper) {
            extend(packetEnd, packetMs);
            return;
        }
        earliestStart = Math.max(lowerBoundMs, end);
        close();
        start = Math.max(arrivalMs, earliestStart);
        end = Math.max(packetEnd, start);
        speechMs = packetMs;
        whisper = packetWhisper;
    }

    private void extend(long packetEnd, long packetMs) {
        end = Math.max(end, packetEnd);
        speechMs += packetMs;
        if (speechMs > OggOpusTrackWriter.BURST_MS) return;
        start = Math.min(start, Math.max(earliestStart, packetEnd - speechMs));
        end = Math.max(end, start + speechMs);
    }

    List<TimeSpan> spans() {
        close();
        return spans;
    }

    List<TimeSpan> whispered() {
        close();
        return whispered;
    }

    static long packetMs(int flags, byte[] data, int offset, int length) {
        if (VoicePacketFlags.has(flags, VoicePacketFlags.ENCRYPTED)) return ASSUMED_PACKET_MS;
        try {
            return VoiceClipFormat.samplesToMs(OpusPacket.samples(data, offset, length));
        } catch (VoiceFormatException invalid) {
            return ASSUMED_PACKET_MS;
        }
    }

    private void close() {
        if (start < 0) return;
        if (end == start) {
            start = -1;
            return;
        }
        TimeSpan span = new TimeSpan(start, end);
        spans.add(span);
        if (whisper) whispered.add(span);
        start = -1;
        end = -1;
    }
}
