package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.network.ModerationPages;
import gg.modl.proto.modl.v1.ModerationStateEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

final class ModerationRounds {
    private final Map<String, Round> incomplete = new HashMap<>();

    synchronized Optional<ModerationStateEvent> accept(ModerationStateEvent event) {
        String source = event.getSourceInstanceId();
        if (event.getPageCount() <= 1) {
            incomplete.remove(source);
            return Optional.of(event);
        }
        if (!isInRange(event)) return Optional.empty();
        Round round = incomplete.get(source);
        if (round == null || !round.holds(event)) {
            if (round != null && round.isNewerThan(event)) return Optional.empty();
            round = new Round(event);
            incomplete.put(source, round);
        }
        if (!round.add(event)) return Optional.empty();
        incomplete.remove(source);
        return Optional.of(round.merged());
    }

    synchronized void retire(String source) {
        incomplete.remove(source);
    }

    synchronized void clear() {
        incomplete.clear();
    }

    private static boolean isInRange(ModerationStateEvent event) {
        return event.getPageCount() <= ModerationPages.MAX_PAGES && event.getPage() >= 0 && event.getPage() < event.getPageCount();
    }

    private static final class Round {
        private final ModerationStateEvent header;
        private final int pageCount;
        private final SortedMap<Integer, ModerationStateEvent> pages = new TreeMap<>();

        private Round(ModerationStateEvent event) {
            this.header = event.toBuilder().clearPage().clearPageCount().clearFrozen().clearStaff().build();
            this.pageCount = event.getPageCount();
        }

        private boolean holds(ModerationStateEvent event) {
            return isSameEpoch(event) && header.getRevision() == event.getRevision() && pageCount == event.getPageCount();
        }

        private boolean isNewerThan(ModerationStateEvent event) {
            return isSameEpoch(event) && header.getRevision() > event.getRevision();
        }

        private boolean isSameEpoch(ModerationStateEvent event) {
            return header.getEpoch().equals(event.getEpoch());
        }

        private boolean add(ModerationStateEvent event) {
            pages.put(event.getPage(), event);
            return pages.size() == pageCount;
        }

        private ModerationStateEvent merged() {
            ModerationStateEvent.Builder merged = header.toBuilder();
            pages.values().forEach(page -> merged.addAllFrozen(page.getFrozenList()).addAllStaff(page.getStaffList()));
            return merged.build();
        }
    }
}
