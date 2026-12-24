package gg.modl.backend.voice.service;

import java.util.List;
import org.jspecify.annotations.Nullable;

public interface LiveVoiceRecords {
    Exported export(String playerUuid);

    Purged purge(String playerUuid);

    record Exported(List<LogEntry> voiceLogs, List<WatchEntry> watched) {
        public static final Exported NOTHING = new Exported(List.of(), List.of());

        public Exported {
            voiceLogs = List.copyOf(voiceLogs);
            watched = List.copyOf(watched);
        }

        boolean isEmpty() {
            return voiceLogs.isEmpty() && watched.isEmpty();
        }
    }

    record LogEntry(String kind, String server, String startedAt, String endedAt, @Nullable String text, @Nullable String clipId) {
    }

    record WatchEntry(String reason, String addedAt, String expiresAt) {
    }

    record Purged(int voiceLogs, int watchEntries) {
        public static final Purged NOTHING = new Purged(0, 0);
    }
}
