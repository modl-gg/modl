package gg.modl.voice.recording;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class WatchList {
    static final long NOT_WATCHED = Long.MAX_VALUE;
    static final WatchList EMPTY = new WatchList(Collections.<UUID, Long>emptyMap(), NOT_WATCHED);

    private final Map<UUID, Long> since;
    private final long everyoneSince;

    private WatchList(Map<UUID, Long> since, long everyoneSince) {
        this.since = since;
        this.everyoneSince = everyoneSince;
    }

    WatchList next(Set<UUID> players, boolean everyone, long nowMs) {
        Map<UUID, Long> watched = new HashMap<>();
        for (UUID player : players) watched.put(player, since.getOrDefault(player, nowMs));
        return new WatchList(watched, everyone ? Math.min(everyoneSince, nowMs) : NOT_WATCHED);
    }

    long since(Speaker speaker) {
        long asEveryone = Math.max(everyoneSince, speaker.noticedAtMs());
        Long named = since.get(speaker.uuid());
        return named == null ? asEveryone : Math.min(named, asEveryone);
    }

    boolean watches(Speaker speaker) {
        return since(speaker) != NOT_WATCHED;
    }
}
