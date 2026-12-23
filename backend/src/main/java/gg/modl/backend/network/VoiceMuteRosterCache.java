package gg.modl.backend.network;

import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

final class VoiceMuteRosterCache {
    static final long PERMANENT = Long.MAX_VALUE;

    private final Clock clock;
    private final Map<String, Source> bySource = new LinkedHashMap<>();

    VoiceMuteRosterCache(Clock clock) {
        this.clock = clock;
    }

    synchronized boolean accept(String coreConnectionId, CoreIdentity core, String sourceInstanceId, VoiceMuteRosterEvent page) {
        Source source = bySource.get(sourceInstanceId);
        if (source == null || !source.core.equals(core)) {
            source = new Source(core);
            bySource.put(sourceInstanceId, source);
        }
        source.connectionId = coreConnectionId;
        source.retireAt = null;
        return source.accept(page);
    }

    synchronized boolean hasRoster(String sourceInstanceId) {
        Source source = bySource.get(sourceInstanceId);
        return source != null && source.revision >= 0;
    }

    synchronized Map<String, Long> merged() {
        long now = clock.millis();
        Map<String, Long> merged = new HashMap<>();
        for (Source source : bySource.values()) {
            source.applied.forEach((player, until) -> {
                if (until > now) {
                    merged.merge(player, until, Math::max);
                }
            });
        }
        return merged;
    }

    synchronized void coreClosed(String coreConnectionId) {
        Instant retireAt = clock.instant().plus(NetworkLimits.RETIRE_AFTER);
        for (Source source : bySource.values()) {
            if (coreConnectionId.equals(source.connectionId) && source.retireAt == null) {
                source.retireAt = retireAt;
            }
        }
    }

    synchronized boolean coreJoined(String sourceInstanceId, CoreIdentity core, String coreConnectionId) {
        Source returning = bySource.get(sourceInstanceId);
        if (returning != null && returning.core.equals(core)) {
            returning.connectionId = coreConnectionId;
            returning.retireAt = null;
        }
        return removeWhere(source -> source.retireAt != null && source.core.equals(core), sourceInstanceId);
    }

    synchronized boolean retireDue() {
        Instant now = clock.instant();
        return removeWhere(source -> source.retireAt != null && !source.retireAt.isAfter(now), null);
    }

    private boolean removeWhere(Predicate<Source> retired, @Nullable String keep) {
        boolean removed = false;
        for (Iterator<Map.Entry<String, Source>> iterator = bySource.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<String, Source> entry = iterator.next();
            if (!entry.getKey().equals(keep) && retired.test(entry.getValue())) {
                iterator.remove();
                removed |= !entry.getValue().applied.isEmpty();
            }
        }
        return removed;
    }

    private static final class Source {
        private final CoreIdentity core;
        private @Nullable String connectionId;
        private @Nullable Instant retireAt;
        private String epoch = "";
        private long revision = -1;
        private Map<String, Long> applied = Map.of();
        private @Nullable Assembly assembling;

        private Source(CoreIdentity core) {
            this.core = core;
        }

        private boolean accept(VoiceMuteRosterEvent page) {
            if (epoch.equals(page.getEpoch()) && page.getRevision() <= revision) {
                return false;
            }
            Assembly current = assembling;
            if (current == null || !current.sameRound(page)) {
                if (current != null && current.epoch.equals(page.getEpoch()) && current.revision > page.getRevision()) {
                    return false;
                }
                current = new Assembly(page.getEpoch(), page.getRevision(), page.getPageCount());
                assembling = current;
            }
            if (!current.add(page)) {
                return false;
            }
            assembling = null;
            epoch = current.epoch;
            revision = current.revision;
            boolean changed = !applied.equals(current.entries);
            applied = Map.copyOf(current.entries);
            return changed;
        }
    }

    private static final class Assembly {
        private final String epoch;
        private final long revision;
        private final int pageCount;
        private final Set<Integer> received = new HashSet<>();
        private final Map<String, Long> entries = new HashMap<>();

        private Assembly(String epoch, long revision, int pageCount) {
            this.epoch = epoch;
            this.revision = revision;
            this.pageCount = pageCount;
        }

        private boolean sameRound(VoiceMuteRosterEvent page) {
            return epoch.equals(page.getEpoch()) && revision == page.getRevision() && pageCount == page.getPageCount();
        }

        private boolean add(VoiceMuteRosterEvent page) {
            if (!received.add(page.getPage())) {
                return false;
            }
            for (VoiceMuteEntry entry : page.getEntriesList()) {
                entries.put(entry.getMinecraftUuid().toLowerCase(Locale.ROOT), entry.hasUntilMs() ? entry.getUntilMs() : PERMANENT);
            }
            return received.size() == pageCount;
        }
    }
}
