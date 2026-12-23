package gg.modl.chat.rules;

final class SpamWindows {
    static final long OFF = -1;

    private final long rateMillis;
    private final long repetitionMillis;
    private final long similarityMillis;

    SpamWindows(long rateMillis, long repetitionMillis, long similarityMillis) {
        this.rateMillis = rateMillis;
        this.repetitionMillis = repetitionMillis;
        this.similarityMillis = similarityMillis;
    }

    boolean isOff() {
        return rateMillis == OFF && repetitionMillis == OFF && similarityMillis == OFF;
    }

    long rateMillis() {
        return rateMillis;
    }

    long repetitionMillis() {
        return repetitionMillis;
    }

    long similarityMillis() {
        return similarityMillis;
    }
}
