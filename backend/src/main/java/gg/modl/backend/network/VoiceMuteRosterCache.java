package gg.modl.backend.network;

import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;

final class VoiceMuteRosterCache {
    static final long PERMANENT = Long.MAX_VALUE;

    private final Clock clock;
    private final RetiringSources<Source> sources;

    VoiceMuteRosterCache(Clock clock) {
        this.clock = clock;
        this.sources = new RetiringSources<>(clock);
    }

    synchronized boolean accept(String coreConnectionId, CoreIdentity core, String sourceInstanceId, VoiceMuteRosterEvent page) {
        return sources.claim(sourceInstanceId, core, coreConnectionId, Source::new).accept(page);
    }

    synchronized boolean hasRoster(String sourceInstanceId) {
        return sources.find(sourceInstanceId).filter(source -> source.epoch != null).isPresent();
    }

    synchronized Map<String, Long> merged() {
        long now = clock.millis();
        Map<String, Long> merged = new HashMap<>();
        for (Source source : sources.all()) {
            source.applied.forEach((player, until) -> {
                if (until > now) {
                    merged.merge(player, until, Math::max);
                }
            });
        }
        return merged;
    }

    synchronized void coreClosed(String coreConnectionId) {
        sources.closed(coreConnectionId);
    }

    synchronized boolean coreJoined(String sourceInstanceId, CoreIdentity core, String coreConnectionId) {
        return muteAnyone(sources.joined(sourceInstanceId, core, coreConnectionId));
    }

    synchronized boolean retireDue() {
        return muteAnyone(sources.due());
    }

    private static boolean muteAnyone(List<Source> removed) {
        return removed.stream().anyMatch(source -> !source.applied.isEmpty());
    }

    private static final class Source {
        private final PageCollector<VoiceMuteRosterEvent> pages = new PageCollector<>();
        private @Nullable String epoch;
        private long revision;
        private Map<String, Long> applied = Map.of();

        private boolean accept(VoiceMuteRosterEvent page) {
            if (page.getEpoch().equals(epoch) && Long.compareUnsigned(page.getRevision(), revision) <= 0) {
                return false;
            }
            return pages.accept(page.getEpoch(), page.getRevision(), page.getPage(), page.getPageCount(), page)
                .map(this::apply)
                .orElse(false);
        }

        private boolean apply(List<VoiceMuteRosterEvent> round) {
            VoiceMuteRosterEvent first = round.get(0);
            epoch = first.getEpoch();
            revision = first.getRevision();
            Map<String, Long> before = applied;
            applied = entriesOf(round);
            return !applied.equals(before);
        }

        private static Map<String, Long> entriesOf(List<VoiceMuteRosterEvent> round) {
            Map<String, Long> entries = new HashMap<>();
            for (VoiceMuteRosterEvent page : round) {
                for (VoiceMuteEntry entry : page.getEntriesList()) {
                    entries.put(entry.getMinecraftUuid().toLowerCase(Locale.ROOT), entry.hasUntilMs() ? entry.getUntilMs() : PERMANENT);
                }
            }
            return Map.copyOf(entries);
        }
    }
}
