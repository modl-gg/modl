package gg.modl.backend.livemoderation.ingest;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record WindowLine(long chatLogId, String playerId, String username, String text, Instant sentAt, @Nullable SpokenLine spoken) {
    private static final long NO_CHAT_LOG = 0L;

    public WindowLine(long chatLogId, String playerId, String username, String text, Instant sentAt) {
        this(chatLogId, playerId, username, text, sentAt, null);
    }

    public static WindowLine spoken(String playerId, String username, String text, Instant spokenAt, SpokenLine spoken) {
        return new WindowLine(NO_CHAT_LOG, playerId, username, text, spokenAt, spoken);
    }

    public boolean quotable() {
        return spoken == null || spoken.kept();
    }
}
