package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.livemoderation.settings.LiveRaidPolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class RaidDetector {
    static final Duration RAID_HOLD = Duration.ofMinutes(10);
    static final int MAX_TRACKED = 10_000;

    private final Map<String, Deque<Mark>> flagged = new HashMap<>();
    private final Map<String, Deque<Mark>> repeats = new HashMap<>();
    private final Map<String, Instant> raidUntil = new HashMap<>();
    private final Map<String, Instant> escalatedRaid = new HashMap<>();

    public synchronized Optional<RaidVerdict> flagged(String server, String playerId, Instant now, int onlinePlayers,
                                                      LiveRaidPolicy policy) {
        Deque<Mark> marks = flagged.computeIfAbsent(server, ignored -> new ArrayDeque<>());
        marks.addLast(new Mark(playerId, now));
        trim(marks, now.minusSeconds(policy.flaggedWindowSeconds()));
        int distinct = distinctPlayers(marks);
        int scaled = Math.max(policy.flaggedFloorPlayers(), (int) Math.ceil(onlinePlayers * policy.flaggedSharePercent() / 100.0));
        return distinct >= scaled ? raid(server, now, RaidKind.FLAGGED_SHARE, distinct) : Optional.empty();
    }

    public synchronized Optional<RaidVerdict> line(String server, String playerId, String normalized, boolean qualifies, Instant now,
                                                   LiveRaidPolicy policy) {
        if (!qualifies || normalized.codePointCount(0, normalized.length()) < policy.repeatMinCharacters()) {
            return Optional.empty();
        }
        String key = server + "\n" + normalized;
        if (!repeats.containsKey(key) && repeats.size() >= MAX_TRACKED) {
            prune(now.minusSeconds(policy.repeatWindowSeconds()));
            if (repeats.size() >= MAX_TRACKED) {
                return Optional.empty();
            }
        }
        Deque<Mark> marks = repeats.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        marks.addLast(new Mark(playerId, now));
        trim(marks, now.minusSeconds(policy.repeatWindowSeconds()));
        int distinct = distinctPlayers(marks);
        return distinct >= policy.repeatPlayers() ? raid(server, now, RaidKind.REPEATED_LINE, distinct) : Optional.empty();
    }

    synchronized boolean inRaid(String server, Instant now) {
        Instant until = raidUntil.get(server);
        return until != null && until.isAfter(now);
    }

    public synchronized Collapse collapse(String server, Instant now) {
        Instant until = raidUntil.get(server);
        if (until == null || !until.isAfter(now)) {
            return Collapse.NONE;
        }
        if (until.equals(escalatedRaid.put(server, until))) {
            return Collapse.COLLAPSED;
        }
        return Collapse.FIRST;
    }

    public synchronized void clear() {
        flagged.clear();
        repeats.clear();
        raidUntil.clear();
        escalatedRaid.clear();
    }

    private Optional<RaidVerdict> raid(String server, Instant now, RaidKind kind, int players) {
        if (inRaid(server, now)) {
            return Optional.empty();
        }
        raidUntil.put(server, now.plus(RAID_HOLD));
        return Optional.of(new RaidVerdict(server, kind, players, now.plus(RAID_HOLD)));
    }

    private void prune(Instant before) {
        Iterator<Map.Entry<String, Deque<Mark>>> entries = repeats.entrySet().iterator();
        while (entries.hasNext()) {
            Deque<Mark> marks = entries.next().getValue();
            trim(marks, before);
            if (marks.isEmpty()) {
                entries.remove();
            }
        }
    }

    private static void trim(Deque<Mark> marks, Instant before) {
        Mark first = marks.peekFirst();
        while (first != null && first.at().isBefore(before)) {
            marks.pollFirst();
            first = marks.peekFirst();
        }
    }

    private static int distinctPlayers(Deque<Mark> marks) {
        Set<String> players = new HashSet<>();
        marks.forEach(mark -> players.add(mark.playerId()));
        return players.size();
    }

    public enum Collapse {
        NONE,
        FIRST,
        COLLAPSED
    }

    public enum RaidKind {
        FLAGGED_SHARE,
        REPEATED_LINE
    }

    public record RaidVerdict(String server, RaidKind kind, int players, Instant until) {
    }

    private record Mark(String playerId, Instant at) {
    }
}
