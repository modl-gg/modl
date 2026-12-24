package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ModerationStateEvent;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

final class ModerationRound {
    private final String epoch;
    private final long revision;
    private final int pageCount;
    private final SortedMap<Integer, ModerationStateEvent> received = new TreeMap<>();

    ModerationRound(ModerationStateEvent first) {
        this.epoch = first.getEpoch();
        this.revision = first.getRevision();
        this.pageCount = first.getPageCount();
    }

    boolean includes(ModerationStateEvent page) {
        return epoch.equals(page.getEpoch()) && revision == page.getRevision() && pageCount == page.getPageCount();
    }

    boolean isNewerThan(ModerationStateEvent page) {
        return epoch.equals(page.getEpoch()) && Long.compareUnsigned(revision, page.getRevision()) > 0;
    }

    Optional<List<ModerationStateEvent>> add(ModerationStateEvent page) {
        received.put(page.getPage(), page);
        return received.size() == pageCount ? Optional.of(List.copyOf(received.values())) : Optional.empty();
    }
}
