package gg.modl.voice.recording;

import gg.modl.voice.format.TimeSpan;

import java.util.ArrayList;
import java.util.List;

final class ManifestSpans {
    private ManifestSpans() {
    }

    static List<TimeSpan> bounded(List<TimeSpan> spans, int limit) {
        List<TimeSpan> bounded = new ArrayList<>(spans);
        long gap = 1;
        while (bounded.size() > limit) {
            bounded = mergedWithin(bounded, gap);
            gap *= 2;
        }
        return bounded;
    }

    private static List<TimeSpan> mergedWithin(List<TimeSpan> spans, long gap) {
        List<TimeSpan> merged = new ArrayList<>(spans.size());
        for (TimeSpan span : spans) {
            int last = merged.size() - 1;
            if (last >= 0 && span.startMs() - merged.get(last).endMs() <= gap) {
                merged.set(last, new TimeSpan(merged.get(last).startMs(), Math.max(merged.get(last).endMs(), span.endMs())));
            } else {
                merged.add(span);
            }
        }
        return merged;
    }
}
