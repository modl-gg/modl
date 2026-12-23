package gg.modl.voice.recording;

import gg.modl.voice.format.TimeSpan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class Intervals {
    private Intervals() {
    }

    static List<TimeSpan> union(List<TimeSpan> left, List<TimeSpan> right) {
        List<TimeSpan> all = new ArrayList<>(left.size() + right.size());
        all.addAll(left);
        all.addAll(right);
        return normalized(all);
    }

    static List<TimeSpan> normalized(List<TimeSpan> spans) {
        List<TimeSpan> sorted = new ArrayList<>(spans);
        sorted.sort(Comparator.comparingLong(TimeSpan::startMs).thenComparingLong(TimeSpan::endMs));
        List<TimeSpan> merged = new ArrayList<>(sorted.size());
        for (TimeSpan span : sorted) {
            if (span.durationMs() == 0) continue;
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

    static List<TimeSpan> intersect(List<TimeSpan> left, List<TimeSpan> right) {
        List<TimeSpan> a = normalized(left);
        List<TimeSpan> b = normalized(right);
        List<TimeSpan> result = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < a.size() && j < b.size()) {
            long start = Math.max(a.get(i).startMs(), b.get(j).startMs());
            long end = Math.min(a.get(i).endMs(), b.get(j).endMs());
            if (start < end) result.add(new TimeSpan(start, end));
            if (a.get(i).endMs() < b.get(j).endMs()) i++;
            else j++;
        }
        return result;
    }

    static long totalMs(List<TimeSpan> spans) {
        long total = 0;
        for (TimeSpan span : spans) total += span.durationMs();
        return total;
    }

    static boolean containsInSorted(List<TimeSpan> sortedSpans, long atMs) {
        int low = 0;
        int high = sortedSpans.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            TimeSpan span = sortedSpans.get(middle);
            if (atMs < span.startMs()) high = middle - 1;
            else if (atMs >= span.endMs()) low = middle + 1;
            else return true;
        }
        return false;
    }
}
