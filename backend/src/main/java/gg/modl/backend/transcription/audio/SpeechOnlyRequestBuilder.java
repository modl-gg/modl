package gg.modl.backend.transcription.audio;

import gg.modl.voice.format.OffsetTable;
import gg.modl.voice.format.OpusTrack;
import gg.modl.voice.format.SpeechOnlyTrackWriter;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceFormatException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

public final class SpeechOnlyRequestBuilder {
    private static final int STREAM_SERIAL = 0x6d6f646c;

    private SpeechOnlyRequestBuilder() {
    }

    public static List<SpeechRequest> build(byte[] archive, int trackOffset, int trackLength, int maxPacketBytes, List<TimeSpan> spans,
                                            long maxRequestMs, long maxRequestBytes) throws AudioFormatException {
        OpusTrack track;
        try {
            track = OpusTrack.read(archive, trackOffset, trackLength, maxPacketBytes);
        } catch (VoiceFormatException e) {
            throw new AudioFormatException("the track is not a valid Ogg Opus stream", e);
        }
        List<SpeechRequest> requests = new ArrayList<>();
        for (List<TimeSpan> group : ProviderSplit.split(spans, maxRequestMs)) {
            fitting(track, group, maxRequestBytes, requests);
        }
        return List.copyOf(requests);
    }

    private static void fitting(OpusTrack track, List<TimeSpan> group, long maxRequestBytes, List<SpeechRequest> requests)
        throws AudioFormatException {
        SpeechRequest request = write(track, group);
        if (request.offsets().sections() == 0) {
            return;
        }
        if (request.sizeBytes() <= maxRequestBytes) {
            requests.add(request);
            return;
        }
        List<List<TimeSpan>> halves = halves(group);
        if (halves.isEmpty()) {
            throw new AudioFormatException("a speech span does not fit the provider's request size");
        }
        for (List<TimeSpan> half : halves) {
            fitting(track, half, maxRequestBytes, requests);
        }
    }

    private static List<List<TimeSpan>> halves(List<TimeSpan> group) {
        if (group.size() > 1) {
            int middle = group.size() / 2;
            return List.of(group.subList(0, middle), group.subList(middle, group.size()));
        }
        TimeSpan only = group.getFirst();
        if (only.durationMs() < 2 * SpeechOnlyTrackWriter.JOIN_MS) {
            return List.of();
        }
        long middle = only.startMs() + only.durationMs() / 2;
        return List.of(List.of(new TimeSpan(only.startMs(), middle)), List.of(new TimeSpan(middle, only.endMs())));
    }

    private static SpeechRequest write(OpusTrack track, List<TimeSpan> group) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            OffsetTable offsets = SpeechOnlyTrackWriter.write(out, STREAM_SERIAL, track, group);
            return new SpeechRequest(out.toByteArray(), offsets, group);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
