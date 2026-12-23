package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.TimeSpan;
import gg.modl.voice.format.VoiceClipScan;
import gg.modl.voice.format.VoiceLimits;

import java.io.ByteArrayOutputStream;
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

    private final VoiceRecorder recorder;
    private final Map<UUID, Long> sentUntil = new HashMap<>();
    private long rejected;

    UtteranceSegmenter(VoiceRecorder recorder) {
        this.recorder = recorder;
    }

    public synchronized List<VoiceSegment> poll(long nowMs) {
        List<VoiceSegment> segments = new ArrayList<>();
        long windowStart = nowMs - recorder.policy().windowMs();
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
            if (nowMs - start >= MAX_SEGMENT_MS) {
                end = start + MAX_SEGMENT_MS;
            } else if (nowMs - start >= MIN_SEGMENT_MS && nowMs - lastEnd >= PAUSE_MS) {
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
            ByteArrayOutputStream[] outputs = new ByteArrayOutputStream[2];
            List<ComposedTrack> tracks = TrackBuilder.build(selected, startMs, endMs, (int) (endMs - startMs), VoiceLimits.MAX_PLASMO_PACKET_BYTES, 1,
                    recorder.currentDecryptor(), recorder.logger(), channels -> {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        outputs[channels - 1] = out;
                        return out;
                    });
            List<VoiceSegment> segments = new ArrayList<>(tracks.size());
            for (ComposedTrack track : tracks) {
                ByteArrayOutputStream out = outputs[track.channels() - 1];
                if (out == null) continue;
                byte[] ogg = out.toByteArray();
                VoiceClipScan.scanSegment(ogg, 0, ogg.length, VoiceLimits.MAX_PLASMO_PACKET_BYTES);
                segments.add(new VoiceSegment(speaker.uuid(), startMs, (int) (endMs - startMs), track.channels(), ogg,
                        relative(channelSpeech(snapshot, track.channels(), speech, tracks.size()), startMs)));
            }
            into.addAll(segments);
        } catch (IOException e) {
            rejected++;
        } finally {
            snapshot.release();
        }
    }

    private static List<TimeSpan> channelSpeech(RingSnapshot snapshot, int channels, List<TimeSpan> speech, int trackCount) {
        if (trackCount == 1) return speech;
        SpeechSpans spans = new SpeechSpans();
        snapshot.visit(new ChannelRecords(channels, spans));
        return Intervals.intersect(spans.spans(), speech);
    }

    private static List<TimeSpan> relative(List<TimeSpan> speech, long startMs) {
        List<TimeSpan> relative = new ArrayList<>(speech.size());
        for (TimeSpan span : speech) relative.add(new TimeSpan(span.startMs() - startMs, span.endMs() - startMs));
        return relative;
    }
}
