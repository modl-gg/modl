package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.proto.fixtures.PagedRoundCases;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class PageCollectorTest {
    private final PageCollector<String> collector = new PageCollector<>();

    static List<PagedRoundCases.Case> sharedCases() {
        return PagedRoundCases.all();
    }

    @ParameterizedTest
    @MethodSource("sharedCases")
    void followsTheSharedPagingRules(PagedRoundCases.Case shared) {
        for (int index = 0; index < shared.pages().size(); index++) {
            assertThat(accept(shared.pages().get(index))).as("page %s", index)
                .isEqualTo(Optional.ofNullable(shared.completed().get(index)));
        }
    }

    private Optional<List<String>> accept(PagedRoundCases.Page page) {
        return collector.accept(page.epoch(), page.revision(), page.page(), page.pageCount(), page.payload());
    }
}
