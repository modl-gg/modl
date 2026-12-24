package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ModerationStateEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class ModerationStateCache {
    private final Clock clock;
    private final Map<String, Entry> bySource = new LinkedHashMap<>();
    private final Map<String, ModerationRound> assembling = new HashMap<>();

    public ModerationStateCache(Clock clock) {
        this.clock = clock;
    }

    synchronized Optional<CoreModeration> put(String coreConnectionId, CoreIdentity core, ModerationStateEvent stamped) {
        return completed(coreConnectionId, stamped).map(pages -> {
            CoreModeration state = CoreModeration.of(stamped.getSourceInstanceId(), pages);
            Entry previous = bySource.get(state.source());
            CoreModeration stored = previous == null ? state : state.replacing(previous.state());
            bySource.put(state.source(), new Entry(coreConnectionId, core, stored, null));
            return stored;
        });
    }

    synchronized List<CoreModeration> current() {
        return bySource.values().stream().map(Entry::state).toList();
    }

    synchronized void coreClosed(String coreConnectionId) {
        assembling.remove(coreConnectionId);
        Instant retireAt = clock.instant().plus(NetworkLimits.RETIRE_AFTER);
        bySource.replaceAll((source, entry) -> entry.coreConnectionId().equals(coreConnectionId) && entry.retireAt() == null
            ? entry.retiringAt(retireAt)
            : entry);
    }

    synchronized List<CoreModeration> coreJoined(String sourceInstanceId, CoreIdentity core, String coreConnectionId) {
        Entry returning = bySource.get(sourceInstanceId);
        if (returning != null) {
            bySource.put(sourceInstanceId, new Entry(coreConnectionId, returning.core(), returning.state(), null));
        }
        return removeWhere(entry -> entry.retireAt() != null && entry.core().equals(core)
            && !entry.state().source().equals(sourceInstanceId));
    }

    synchronized List<CoreModeration> retireDue() {
        Instant now = clock.instant();
        return removeWhere(entry -> entry.retireAt() != null && !entry.retireAt().isAfter(now));
    }

    private Optional<List<ModerationStateEvent>> completed(String coreConnectionId, ModerationStateEvent page) {
        if (page.getPageCount() <= 1) {
            assembling.remove(coreConnectionId);
            return Optional.of(List.of(page));
        }
        ModerationRound round = assembling.get(coreConnectionId);
        if (round == null || !round.includes(page)) {
            if (round != null && round.isNewerThan(page)) {
                return Optional.empty();
            }
            round = new ModerationRound(page);
            assembling.put(coreConnectionId, round);
        }
        Optional<List<ModerationStateEvent>> pages = round.add(page);
        if (pages.isPresent()) {
            assembling.remove(coreConnectionId);
        }
        return pages;
    }

    private List<CoreModeration> removeWhere(Predicate<Entry> retired) {
        List<CoreModeration> removed = new ArrayList<>();
        for (Iterator<Entry> iterator = bySource.values().iterator(); iterator.hasNext(); ) {
            Entry entry = iterator.next();
            if (retired.test(entry)) {
                iterator.remove();
                removed.add(entry.state().retired());
            }
        }
        return removed;
    }

    private record Entry(String coreConnectionId, CoreIdentity core, CoreModeration state, @Nullable Instant retireAt) {
        Entry retiringAt(Instant at) {
            return new Entry(coreConnectionId, core, state, at);
        }
    }
}
