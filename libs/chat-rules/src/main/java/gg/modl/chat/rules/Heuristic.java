package gg.modl.chat.rules;

public enum Heuristic {
    MESSAGE_RATE("message_rate", Bounds.of(2, SpeakerHistory.TIMESTAMPS), Bounds.of(1, 60)),
    REPETITION("repetition", Bounds.of(2, SpeakerHistory.MESSAGES + 1), Bounds.of(1, 3600)),
    SIMILARITY("similarity", Bounds.of(2, SpeakerHistory.MESSAGES + 1), Bounds.of(1, 3600)),
    CAPS("caps", Bounds.of(50, 100), Bounds.UNUSED),
    LINKS("links", Bounds.UNUSED, Bounds.UNUSED),
    IP_ADDRESSES("ip_addresses", Bounds.UNUSED, Bounds.UNUSED),
    NEW_ACCOUNTS("new_accounts", Bounds.of(1, 720), Bounds.UNUSED);

    private final String id;
    private final Bounds threshold;
    private final Bounds windowSeconds;

    Heuristic(String id, Bounds threshold, Bounds windowSeconds) {
        this.id = id;
        this.threshold = threshold;
        this.windowSeconds = windowSeconds;
    }

    public String id() {
        return id;
    }

    public Bounds threshold() {
        return threshold;
    }

    public Bounds windowSeconds() {
        return windowSeconds;
    }

    public static final class Bounds {
        static final Bounds UNUSED = new Bounds(0, 0, false);

        private final int min;
        private final int max;
        private final boolean used;

        private Bounds(int min, int max, boolean used) {
            this.min = min;
            this.max = max;
            this.used = used;
        }

        static Bounds of(int min, int max) {
            return new Bounds(min, max, true);
        }

        public boolean isUsed() {
            return used;
        }

        public int min() {
            return min;
        }

        public int max() {
            return max;
        }

        boolean admits(long value) {
            return !used || (value >= min && value <= max);
        }
    }
}
