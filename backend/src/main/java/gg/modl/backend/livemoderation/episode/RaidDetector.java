package gg.modl.backend.livemoderation.episode;

import gg.modl.backend.livemoderation.RecentlyUsed;
import gg.modl.backend.livemoderation.settings.LiveRaidPolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class RaidDetector {
    static final Duration RAID_HOLD = Duration.ofMinutes(10);
    static final int MAX_SERVERS = 256;
    static final int MAX_TRACKED = 10_000;
    static final int MAX_RAID_LINES = 64;
    static final int MAX_RAID_PLAYERS = 10_000;
    static final int MAX_LEADS = 3;

    private final Map<String, Deque<Mark>> flagged = RecentlyUsed.atMost(MAX_SERVERS);
    private final Map<String, Deque<Mark>> repeats = new HashMap<>();
    private final Map<String, Raid> raids = RecentlyUsed.atMost(MAX_SERVERS);

    public static String normalized(String text) {
        return text.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    public synchronized Optional<RaidVerdict> flagged(String server, String playerId, Instant now, int onlinePlayers,
                                                      LiveRaidPolicy policy) {
        Deque<Mark> marks = flagged.computeIfAbsent(server, ignored -> new ArrayDeque<>());
        marks.addLast(new Mark(playerId, now));
        trim(marks, now.minusSeconds(policy.flaggedWindowSeconds()));
        Set<String> players = distinctPlayers(marks);
        int scaled = Math.max(policy.flaggedFloorPlayers(), (int) Math.ceil(onlinePlayers * policy.flaggedSharePercent() / 100.0));
        if (players.size() < scaled) {
            return Optional.empty();
        }
        Raid active = active(server, now);
        if (active != null) {
            active.addPlayers(players);
            return Optional.empty();
        }
        return Optional.of(start(server, now, RaidKind.FLAGGED_SHARE, players, null));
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
        Set<String> players = distinctPlayers(marks);
        if (players.size() < policy.repeatPlayers()) {
            return Optional.empty();
        }
        Raid active = active(server, now);
        if (active != null) {
            active.join(players, normalized);
            return Optional.empty();
        }
        return Optional.of(start(server, now, RaidKind.REPEATED_LINE, players, normalized));
    }

    synchronized boolean inRaid(String server, Instant now) {
        return active(server, now) != null;
    }

    public synchronized Collapse collapse(String server, String playerId, Collection<String> normalizedLines, boolean exempt,
                                          Instant now) {
        Raid raid = active(server, now);
        if (raid == null || exempt || !raid.involves(playerId, normalizedLines)) {
            return Collapse.NONE;
        }
        return raid.collapse(playerId);
    }

    public synchronized void settled(String server, String playerId, boolean ticketed) {
        Raid raid = raids.get(server);
        if (raid != null) {
            raid.settled(playerId, ticketed);
        }
    }

    public synchronized void clear() {
        flagged.clear();
        repeats.clear();
        raids.clear();
    }

    private @Nullable Raid active(String server, Instant now) {
        Raid raid = raids.get(server);
        return raid != null && raid.until.isAfter(now) ? raid : null;
    }

    private RaidVerdict start(String server, Instant now, RaidKind kind, Set<String> players, @Nullable String line) {
        Instant until = now.plus(RAID_HOLD);
        raids.put(server, new Raid(players, line, until));
        return new RaidVerdict(server, kind, players.size(), until);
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
        marks.removeIf(mark -> mark.at().isBefore(before));
    }

    private static Set<String> distinctPlayers(Deque<Mark> marks) {
        Set<String> players = new HashSet<>();
        marks.forEach(mark -> players.add(mark.playerId()));
        return players;
    }

    public enum Collapse {
        NONE,
        LEAD,
        WAITING,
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

    private static final class Raid {
        private final Set<String> players;
        private final Set<String> lines = new HashSet<>();
        private final Instant until;
        private @Nullable String leadPlayer;
        private int leads;
        private boolean ticketed;

        private Raid(Set<String> players, @Nullable String line, Instant until) {
            this.players = new HashSet<>();
            this.until = until;
            addPlayers(players);
            if (line != null) {
                lines.add(line);
            }
        }

        private void join(Set<String> repeaters, String line) {
            addPlayers(repeaters);
            if (lines.size() < MAX_RAID_LINES) {
                lines.add(line);
            }
        }

        private void addPlayers(Set<String> joining) {
            for (String player : joining) {
                if (players.size() >= MAX_RAID_PLAYERS) {
                    return;
                }
                players.add(player);
            }
        }

        private Collapse collapse(String playerId) {
            if (ticketed) {
                return Collapse.COLLAPSED;
            }
            if (leadPlayer != null) {
                return Collapse.WAITING;
            }
            if (leads == MAX_LEADS) {
                return Collapse.COLLAPSED;
            }
            leadPlayer = playerId;
            leads++;
            return Collapse.LEAD;
        }

        private void settled(String playerId, boolean withTicket) {
            if (playerId.equals(leadPlayer)) {
                leadPlayer = null;
                ticketed = withTicket;
            }
        }

        private boolean involves(String playerId, Collection<String> normalizedLines) {
            return players.contains(playerId) || normalizedLines.stream().anyMatch(lines::contains);
        }
    }
}
