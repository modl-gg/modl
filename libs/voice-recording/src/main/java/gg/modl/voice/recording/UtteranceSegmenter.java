package gg.modl.voice.recording;

import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceLimits;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class UtteranceSegmenter {
    public static final long MIN_SEGMENT_MS = 10_000L;
    public static final long MAX_SEGMENT_MS = 30_000L;
    public static final long PAUSE_MS = 1_500L;
    static final long EVICTION_MARGIN_MS = 5_000L;

    private final VoiceRecorder recorder;
    private final Map<UUID, Long> sentUntil = new HashMap<>();
    private long shortestMs = MIN_SEGMENT_MS;
    private long longestMs = MAX_SEGMENT_MS;
    private long rejected;

    UtteranceSegmenter(VoiceRecorder recorder) {
        this.recorder = recorder;
    }

    public synchronized void lengths(long minMs, long maxMs) {
        longestMs = Math.max(1L, Math.min(MAX_SEGMENT_MS, maxMs));
        shortestMs = Math.max(1L, Math.min(longestMs, minMs));
    }

    public synchronized List<VoiceSegment> poll(long nowMs) {
        List<VoiceSegment> segments = new ArrayList<>();
        long windowMs = recorder.policy().windowMs();
        long windowStart = nowMs - windowMs;
        long longest = Math.min(longestMs, windowMs - EVICTION_MARGIN_MS);
        sentUntil.keySet().retainAll(recorder.watchedSpeakers());
        for (UUID uuid : recorder.watchedSpeakers()) {
            Speaker speaker = recorder.speaker(uuid);
            if (speaker == null) continue;
            SpeakerRing ring = speaker.ring();
            if (ring == null) continue;
            long from = Math.max(windowStart, sentUntil.getOrDefault(uuid, windowStart));
            SpeechSpans spans = new SpeechSpans();
            ring.visit(from, nowMs, spans);
            List<TimeSpan> speech = spans.spans();
            if (speech.isEmpty()) continue;
            long start = speech.get(0).startMs();
            long lastEnd = speech.get(speech.size() - 1).endMs();
            long end;
            if (nowMs - start >= longest) {
                end = start + longest;
            } else if (nowMs - start >= shortestMs && nowMs - lastEnd >= PAUSE_MS) {
                end = lastEnd;
            } else {
                continue;
            }
            sentUntil.put(uuid, end);
            addSegments(segments, speaker, ring, start, end);
        }
        return segments;
    }

    public synchronized long rejectedSegments() {
        return rejected;
    }

    private void addSegments(List<VoiceSegment> into, Speaker speaker, SpeakerRing ring, long startMs, long endMs) {
        RingSnapshot snapshot = ring.snapshot(startMs, endMs);
        if (snapshot == null) return;
        try {
            SpeechSpans spans = new SpeechSpans();
            snapshot.visit(spans);
            List<TimeSpan> speech = Intervals.intersect(spans.spans(), ReporterView.window(startMs, endMs));
            SelectedTrack selected = new SelectedTrack(new CapturedSpeaker(speaker.uuid(), speaker.name(), snapshot,
                    Collections.<AudienceSample>emptyList(), Collections.<TimeSpan>emptyList()), VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, speech);
            TrackMeasure[] measures = new TrackMeasure[2];
            List<ComposedTrack> tracks = build(selected, startMs, endMs, channels -> {
                TrackMeasure measure = new TrackMeasure();
                measures[channels - 1] = measure;
                return measure;
            });
            long bytes = 0;
            for (ComposedTrack track : tracks) bytes += measured(measures, track).size();
            EvidenceShare share = recorder.share();
            if (!share.reserve(bytes)) {
                rejected++;
                return;
            }
            boolean handedOver = false;
            try {
                into.addAll(write(share, speaker, selected, tracks, measures, startMs, endMs));
                handedOver = true;
            } finally {
                if (!handedOver) share.releaseReservation(bytes);
            }
        } catch (IOException e) {
            rejected++;
        } finally {
            snapshot.release();
        }
    }

    private List<VoiceSegment> write(EvidenceShare share, Speaker speaker, SelectedTrack selected, List<ComposedTrack> tracks, TrackMeasure[] measures,
                                     long startMs, long endMs) throws IOException {
        byte[][] arrays = new byte[2][];
        ArraySlice[] slices = new ArraySlice[2];
        for (ComposedTrack track : tracks) {
            long size = measured(measures, track).size();
            if (size > Integer.MAX_VALUE) throw new IOException("A segment is too large");
            byte[] array = new byte[(int) size];
            arrays[track.channels() - 1] = array;
            slices[track.channels() - 1] = new ArraySlice(array, 0, array.length);
        }
        build(selected, startMs, endMs, channels -> {
            ArraySlice slice = slices[channels - 1];
            if (slice == null) throw new IOException("A segment track appeared that was not measured");
            return slice;
        });
        List<VoiceSegment> segments = new ArrayList<>(tracks.size());
        for (ComposedTrack track : tracks) {
            ArraySlice slice = slices[track.channels() - 1];
            byte[] ogg = arrays[track.channels() - 1];
            if (slice == null || ogg == null || !slice.matches(measured(measures, track).crc())) throw new IOException("A segment changed between measuring and writing");
            VoiceClipScan.scanSegment(ogg, 0, ogg.length, VoiceLimits.MAX_PLASMO_PACKET_BYTES);
        }
        for (ComposedTrack track : tracks) {
            byte[] ogg = arrays[track.channels() - 1];
            if (ogg == null) continue;
            segments.add(new VoiceSegment(speaker.uuid(), startMs, (int) (endMs - startMs), track.channels(), ogg,
                    relative(track.spans(), startMs), share));
        }
        return segments;
    }

    private List<ComposedTrack> build(SelectedTrack selected, long startMs, long endMs, TrackOutputs outputs) throws IOException {
        return TrackBuilder.build(selected, startMs, endMs, (int) (endMs - startMs), VoiceLimits.MAX_PLASMO_PACKET_BYTES, 1,
                recorder.currentDecryptor(), recorder.logger(), outputs);
    }

    private static TrackMeasure measured(TrackMeasure[] measures, ComposedTrack track) throws IOException {
        TrackMeasure measure = measures[track.channels() - 1];
        if (measure == null) throw new IOException("A segment track was built without being measured");
        return measure;
    }

    private static List<TimeSpan> relative(List<TimeSpan> speech, long startMs) {
        List<TimeSpan> relative = new ArrayList<>(speech.size());
        for (TimeSpan span : speech) relative.add(new TimeSpan(span.startMs() - startMs, span.endMs() - startMs));
        return relative;
    }
}
