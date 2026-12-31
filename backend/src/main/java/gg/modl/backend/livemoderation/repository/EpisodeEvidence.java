package gg.modl.backend.livemoderation.repository;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record EpisodeEvidence(long chatLogId, @Nullable String username, String text, Instant sentAt, String serverName,
                              boolean bySubject, @Nullable SpokenQuote spoken) {
    private static final long NO_CHAT_LOG = 0L;
    private static final String TEXT_STAYS_IN_THE_TRANSCRIPT = "";

    public static EpisodeEvidence chat(long chatLogId, String username, String text, Instant sentAt, String serverName,
                                       boolean bySubject) {
        return new EpisodeEvidence(chatLogId, username, text, sentAt, serverName, bySubject, null);
    }

    public static EpisodeEvidence voice(SpokenQuote spoken, Instant spokenAt, String serverName, boolean bySubject) {
        return new EpisodeEvidence(NO_CHAT_LOG, null, TEXT_STAYS_IN_THE_TRANSCRIPT, spokenAt, serverName, bySubject, spoken);
    }

    public record SpokenQuote(String clipId, String speakerUuid, String lineKey) {
    }
}
