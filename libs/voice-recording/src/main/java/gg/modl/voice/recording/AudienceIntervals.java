package gg.modl.voice.recording;

import gg.modl.voice.format.TimeSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class AudienceIntervals {
    static final long SAMPLE_VALIDITY_MS = 2_000L;

    private AudienceIntervals() {
    }

    static List<TimeSpan> heardBy(List<AudienceSample> samples, UUID listener, long fromMs, long toMs) {
        List<TimeSpan> heard = new ArrayList<>();
        for (int i = 0; i < samples.size(); i++) {
            AudienceSample sample = samples.get(i);
            if (!sample.heardBy(listener)) continue;
            long end = sample.atMs() + SAMPLE_VALIDITY_MS;
            if (i + 1 < samples.size()) end = Math.min(end, samples.get(i + 1).atMs());
            long start = Math.max(fromMs, sample.atMs());
            end = Math.min(toMs, end);
            if (start < end) heard.add(new TimeSpan(start, end));
        }
        return Intervals.normalized(heard);
    }
}
