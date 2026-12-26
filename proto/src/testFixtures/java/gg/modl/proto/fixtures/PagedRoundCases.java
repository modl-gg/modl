package gg.modl.proto.fixtures;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class PagedRoundCases {
    private static final List<String> INCOMPLETE = null;

    private PagedRoundCases() {
    }

    public static List<Case> all() {
        return Collections.unmodifiableList(Arrays.asList(
                new Case("page count 1 and page count 0",
                        pages(page("a", 1, 0, 1, "only"), page("a", 2, 0, 0, "next only")),
                        completed(payloads("only"), payloads("next only"))),
                new Case("in order",
                        pages(page("a", 1, 0, 2, "first"), page("a", 1, 1, 2, "second")),
                        completed(INCOMPLETE, payloads("first", "second"))),
                new Case("reversed",
                        pages(page("a", 1, 1, 2, "second"), page("a", 1, 0, 2, "first")),
                        completed(INCOMPLETE, payloads("first", "second"))),
                new Case("repeated page",
                        pages(page("a", 1, 0, 2, "first"), page("a", 1, 0, 2, "first again"), page("a", 1, 1, 2, "second")),
                        completed(INCOMPLETE, INCOMPLETE, payloads("first again", "second"))),
                new Case("older revision",
                        pages(page("a", 2, 0, 2, "first"), page("a", 1, 1, 2, "older"), page("a", 2, 1, 2, "second")),
                        completed(INCOMPLETE, INCOMPLETE, payloads("first", "second"))),
                new Case("older single page",
                        pages(page("a", 2, 0, 2, "first"), page("a", 1, 0, 1, "older"), page("a", 2, 1, 2, "second")),
                        completed(INCOMPLETE, INCOMPLETE, payloads("first", "second"))),
                new Case("newer revision",
                        pages(page("a", 1, 0, 2, "older"), page("a", 2, 1, 2, "second"), page("a", 2, 0, 2, "first")),
                        completed(INCOMPLETE, INCOMPLETE, payloads("first", "second"))),
                new Case("other epoch",
                        pages(page("a", 5, 0, 2, "older"), page("b", 1, 1, 2, "second"), page("b", 1, 0, 2, "first")),
                        completed(INCOMPLETE, INCOMPLETE, payloads("first", "second"))),
                new Case("other page count",
                        pages(page("a", 1, 0, 2, "older"), page("a", 1, 0, 3, "first"), page("a", 1, 1, 3, "second"),
                                page("a", 1, 2, 3, "third")),
                        completed(INCOMPLETE, INCOMPLETE, INCOMPLETE, payloads("first", "second", "third"))),
                new Case("page out of range",
                        pages(page("a", 1, 0, 2, "first"), page("a", 1, 2, 2, "outside"), page("a", 1, 1, 2, "second")),
                        completed(INCOMPLETE, INCOMPLETE, payloads("first", "second"))),
                new Case("unsigned revisions",
                        pages(page("a", Long.MAX_VALUE, 0, 2, "older"), page("a", Long.MIN_VALUE, 0, 2, "first"),
                                page("a", Long.MAX_VALUE, 1, 2, "older"), page("a", Long.MIN_VALUE, 1, 2, "second")),
                        completed(INCOMPLETE, INCOMPLETE, INCOMPLETE, payloads("first", "second")))));
    }

    private static Page page(String epoch, long revision, int page, int pageCount, String payload) {
        return new Page(epoch, revision, page, pageCount, payload);
    }

    private static List<Page> pages(Page... pages) {
        return fixed(pages);
    }

    private static List<String> payloads(String... payloads) {
        return fixed(payloads);
    }

    @SafeVarargs
    private static List<List<String>> completed(List<String>... completed) {
        return fixed(completed);
    }

    @SafeVarargs
    private static <T> List<T> fixed(T... values) {
        return Collections.unmodifiableList(new ArrayList<>(Arrays.asList(values)));
    }

    public static final class Page {
        private final String epoch;
        private final long revision;
        private final int page;
        private final int pageCount;
        private final String payload;

        private Page(String epoch, long revision, int page, int pageCount, String payload) {
            this.epoch = epoch;
            this.revision = revision;
            this.page = page;
            this.pageCount = pageCount;
            this.payload = payload;
        }

        public String epoch() {
            return epoch;
        }

        public long revision() {
            return revision;
        }

        public int page() {
            return page;
        }

        public int pageCount() {
            return pageCount;
        }

        public String payload() {
            return payload;
        }
    }

    public static final class Case {
        private final String name;
        private final List<Page> pages;
        private final List<List<String>> completed;

        private Case(String name, List<Page> pages, List<List<String>> completed) {
            this.name = name;
            this.pages = pages;
            this.completed = completed;
        }

        public String name() {
            return name;
        }

        public List<Page> pages() {
            return pages;
        }

        public List<List<String>> completed() {
            return completed;
        }

        @Override
        public String toString() {
            return name;
        }
    }
}
