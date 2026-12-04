package gg.modl.backend.hostedimport.service;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.hostedimport.archive.ArchiveDocument;
import gg.modl.backend.hostedimport.mapping.StaffPlan;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class StaffPageTest {
    private static final List<StaffPlan.Candidate> CANDIDATES = IntStream.range(0, 5).mapToObj(StaffPageTest::candidate).toList();

    @Test
    void aPageCarriesItsSliceAndTheTotalOfTheSamePlan() {
        StaffPage first = StaffPage.of(CANDIDATES, 0, 2);
        StaffPage last = StaffPage.of(CANDIDATES, 4, 2);

        assertThat(first.candidates()).extracting(StaffPlan.Candidate::sourceId).containsExactly("s0", "s1");
        assertThat(first.total()).isEqualTo(5);
        assertThat(first.nextOffset()).hasValue(2);
        assertThat(last.candidates()).extracting(StaffPlan.Candidate::sourceId).containsExactly("s4");
        assertThat(last.nextOffset()).isEmpty();
    }

    @Test
    void anOffsetPastTheEndIsAnEmptyLastPage() {
        StaffPage beyond = StaffPage.of(CANDIDATES, 50, 2);

        assertThat(beyond.candidates()).isEmpty();
        assertThat(beyond.offset()).isEqualTo(5);
        assertThat(beyond.total()).isEqualTo(5);
        assertThat(beyond.nextOffset()).isEmpty();
    }

    private static StaffPlan.Candidate candidate(int index) {
        return new StaffPlan.Candidate("s" + index, "staff-" + index, "mod" + index + "@example.com", "mod" + index, null, "", List.of(),
            null, null, null, ArchiveDocument.of(Map.<String, Object>of("_id", "s" + index)));
    }
}
