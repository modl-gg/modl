package gg.modl.voice.format;

public final class TimeSpan {
    private final long startMs;
    private final long endMs;

    public TimeSpan(long startMs, long endMs) {
        if (endMs < startMs) throw new IllegalArgumentException("A span cannot end before it starts");
        this.startMs = startMs;
        this.endMs = endMs;
    }

    public long startMs() {
        return startMs;
    }

    public long endMs() {
        return endMs;
    }

    public long durationMs() {
        return endMs - startMs;
    }

    public boolean overlaps(long fromMs, long toMs) {
        return startMs < toMs && endMs > fromMs;
    }

    public boolean contains(long atMs) {
        return atMs >= startMs && atMs < endMs;
    }

    public TimeSpan clip(long fromMs, long toMs) {
        return new TimeSpan(Math.max(startMs, fromMs), Math.min(endMs, toMs));
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof TimeSpan)) return false;
        TimeSpan span = (TimeSpan) other;
        return span.startMs == startMs && span.endMs == endMs;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(startMs) * 31 + Long.hashCode(endMs);
    }

    @Override
    public String toString() {
        return startMs + "-" + endMs;
    }
}
