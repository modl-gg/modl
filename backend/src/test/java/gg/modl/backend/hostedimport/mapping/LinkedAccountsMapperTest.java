package gg.modl.backend.hostedimport.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.hostedimport.archive.ArchiveDocument;
import gg.modl.backend.hostedimport.mapping.LinkedAccountsMapper.LinkedAccounts;
import gg.modl.backend.hostedimport.model.IssueCode;
import gg.modl.backend.hostedimport.model.IssueEntry;
import gg.modl.backend.hostedimport.model.IssueLog;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LinkedAccountsMapperTest {
    private static final String PLAYER = "0b7e8a3c-6c55-4b3a-9d8a-111111111111";
    private static final String LINKED = "0b7e8a3c-6c55-4b3a-9d8a-222222222222";

    private final IssueLog issues = new IssueLog();
    private final LinkedAccountsMapper mapper = new LinkedAccountsMapper(issues);

    @Test
    void linksAreDistinctAndNeverPointAtThePlayerItself() {
        assertThat(mapper.map(player(List.of(LINKED, PLAYER, LINKED.replace("-", ""), LINKED))))
            .contains(new LinkedAccounts(PLAYER, List.of(LINKED)));
        assertThat(issues.tally().issues()).isEmpty();
    }

    @Test
    void anUnreadableLinkIsReportedWithThePlayerAndTheOthersStay() {
        assertThat(mapper.map(player(List.of("not-a-uuid", LINKED)))).contains(new LinkedAccounts(PLAYER, List.of(LINKED)));
        assertThat(issues.tally().issues()).containsEntry(IssueCode.REFERENCE_DANGLING, new IssueEntry(1, List.of(PLAYER)));
    }

    @Test
    void aPlayerWithoutAnotherAccountHasNoLinks() {
        assertThat(mapper.map(player(List.of(PLAYER)))).isEmpty();
        assertThat(mapper.map(ArchiveDocument.of(Map.of("minecraftUuid", PLAYER)))).isEmpty();
        assertThat(mapper.map(ArchiveDocument.of(Map.of("data", Map.of("linkedAccounts", List.of(LINKED)))))).isEmpty();
    }

    private static ArchiveDocument player(List<String> linked) {
        return ArchiveDocument.of(Map.of("minecraftUuid", PLAYER, "data", Map.of("linkedAccounts", linked)));
    }
}
