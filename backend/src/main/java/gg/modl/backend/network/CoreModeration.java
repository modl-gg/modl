package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ModerationStateEvent;
import java.util.ArrayList;
import java.util.List;

record CoreModeration(String source, List<ModerationStateEvent> pages, int mostPages) {
    private static final String PAGE_SOURCE_SEPARATOR = "#";

    CoreModeration {
        pages = List.copyOf(pages);
    }

    static CoreModeration of(String source, List<ModerationStateEvent> pages) {
        return new CoreModeration(source, pages, pages.size());
    }

    CoreModeration replacing(CoreModeration earlier) {
        return new CoreModeration(source, pages, Math.max(mostPages, earlier.mostPages));
    }

    CoreModeration retired() {
        return new CoreModeration(source, List.of(retired(source)), mostPages);
    }

    List<ModerationStateEvent> asSeparateSources() {
        List<ModerationStateEvent> sources = new ArrayList<>();
        for (int page = 0; page < mostPages; page++) {
            sources.add(page < pages.size()
                ? pages.get(page).toBuilder().setSourceInstanceId(sourceOf(page)).clearPage().clearPageCount().build()
                : retired(sourceOf(page)));
        }
        return List.copyOf(sources);
    }

    private String sourceOf(int page) {
        return page == 0 ? source : source + PAGE_SOURCE_SEPARATOR + page;
    }

    private static ModerationStateEvent retired(String source) {
        return ModerationStateEvent.newBuilder().setSourceInstanceId(source).setRetired(true).build();
    }
}
