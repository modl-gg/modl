package gg.modl.minecraft.core.network;

import gg.modl.proto.fixtures.PagedRoundCases;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PageCollectorTest {
    private final PageCollector<String> collector = new PageCollector<>();

    static List<PagedRoundCases.Case> sharedCases() {
        return PagedRoundCases.all();
    }

    @ParameterizedTest
    @MethodSource("sharedCases")
    void followsTheSharedPagingRules(PagedRoundCases.Case shared) {
        for (int index = 0; index < shared.pages().size(); index++) {
            assertEquals(Optional.ofNullable(shared.completed().get(index)), accept(shared.pages().get(index)),
                    "page " + index);
        }
    }

    private Optional<List<String>> accept(PagedRoundCases.Page page) {
        return collector.accept(page.epoch(), page.revision(), page.page(), page.pageCount(), page.payload());
    }
}
