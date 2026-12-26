package gg.modl.minecraft.core.network;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

public final class PageCollector<P> {
    private @Nullable Round<P> round;

    public Optional<List<P>> accept(String epoch, long revision, int page, int pageCount, P payload) {
        Round<P> current = round;
        if (current != null && current.isNewerThan(epoch, revision)) return Optional.empty();
        if (pageCount <= 1) {
            round = null;
            return Optional.of(Collections.singletonList(payload));
        }
        if (page < 0 || page >= pageCount) return Optional.empty();
        if (current == null || !current.holds(epoch, revision, pageCount)) {
            current = new Round<>(epoch, revision, pageCount);
            round = current;
        }
        if (!current.add(page, payload)) return Optional.empty();
        round = null;
        return Optional.of(current.payloads());
    }

    private static final class Round<P> {
        private final String epoch;
        private final long revision;
        private final int pageCount;
        private final SortedMap<Integer, P> pages = new TreeMap<>();

        private Round(String epoch, long revision, int pageCount) {
            this.epoch = epoch;
            this.revision = revision;
            this.pageCount = pageCount;
        }

        private boolean isNewerThan(String otherEpoch, long otherRevision) {
            return epoch.equals(otherEpoch) && Long.compareUnsigned(revision, otherRevision) > 0;
        }

        private boolean holds(String otherEpoch, long otherRevision, int otherPageCount) {
            return epoch.equals(otherEpoch) && revision == otherRevision && pageCount == otherPageCount;
        }

        private boolean add(int page, P payload) {
            pages.put(page, payload);
            return pages.size() == pageCount;
        }

        private List<P> payloads() {
            return Collections.unmodifiableList(new ArrayList<>(pages.values()));
        }
    }
}
