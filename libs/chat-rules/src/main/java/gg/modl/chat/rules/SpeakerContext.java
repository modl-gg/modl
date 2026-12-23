package gg.modl.chat.rules;

import org.jspecify.annotations.Nullable;

public final class SpeakerContext {
    private static final long UNKNOWN_AGE = -1;

    private final @Nullable SpeakerHistory history;
    private final long nowMillis;
    private final long accountAgeMillis;

    private SpeakerContext(@Nullable SpeakerHistory history, long nowMillis, long accountAgeMillis) {
        this.history = history;
        this.nowMillis = nowMillis;
        this.accountAgeMillis = accountAgeMillis;
    }

    public static SpeakerContext of(SpeakerHistory history, long nowMillis) {
        return new SpeakerContext(history, nowMillis, UNKNOWN_AGE);
    }

    public static SpeakerContext withoutHistory(long nowMillis) {
        return new SpeakerContext(null, nowMillis, UNKNOWN_AGE);
    }

    public SpeakerContext withAccountAge(long accountAgeMillis) {
        if (accountAgeMillis < 0) {
            throw new IllegalArgumentException("An account age cannot be negative");
        }
        return new SpeakerContext(history, nowMillis, accountAgeMillis);
    }

    @Nullable SpeakerHistory history() {
        return history;
    }

    long nowMillis() {
        return nowMillis;
    }

    boolean isNewerThan(long ageMillis) {
        return accountAgeMillis != UNKNOWN_AGE && accountAgeMillis < ageMillis;
    }
}
