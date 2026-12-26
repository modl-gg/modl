package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.network.ModerationPages;
import gg.modl.minecraft.core.network.PageCollector;
import gg.modl.proto.modl.v1.ModerationStateEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class ModerationRounds {
    private final Map<String, PageCollector<ModerationStateEvent>> collectors = new HashMap<>();

    synchronized Optional<ModerationStateEvent> accept(ModerationStateEvent event) {
        if (event.getPageCount() > ModerationPages.MAX_PAGES) return Optional.empty();
        String source = event.getSourceInstanceId();
        Optional<List<ModerationStateEvent>> pages = collectors.computeIfAbsent(source, ignored -> new PageCollector<>())
                .accept(event.getEpoch(), event.getRevision(), event.getPage(), event.getPageCount(), event);
        if (pages.isPresent()) collectors.remove(source);
        return pages.map(ModerationRounds::merged);
    }

    synchronized void retire(String source) {
        collectors.remove(source);
    }

    synchronized void clear() {
        collectors.clear();
    }

    private static ModerationStateEvent merged(List<ModerationStateEvent> pages) {
        ModerationStateEvent first = pages.get(0);
        if (pages.size() == 1) return first;
        ModerationStateEvent.Builder merged = first.toBuilder().clearPage().clearPageCount();
        for (ModerationStateEvent page : pages.subList(1, pages.size())) {
            merged.addAllFrozen(page.getFrozenList()).addAllStaff(page.getStaffList());
        }
        return merged.build();
    }
}
