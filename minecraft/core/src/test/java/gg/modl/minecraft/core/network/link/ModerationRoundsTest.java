package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.network.ModerationPages;
import gg.modl.proto.modl.v1.FrozenPlayer;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ModerationRoundsTest {
    private final ModerationRounds rounds = new ModerationRounds();

    @Test
    void aStateWithoutPagesIsCompleteAtOnce() {
        ModerationStateEvent state = ModerationStateEvent.newBuilder().setSourceInstanceId("proxy").setEpoch("e").setRevision(1).build();

        assertEquals(Optional.of(state), rounds.accept(state));
    }

    @Test
    void aRoundIsMergedOnceEveryPageArrivedInAnyOrder() {
        ModerationStateEvent first = page("proxy", 1, 0, 2);
        ModerationStateEvent second = page("proxy", 1, 1, 2);

        assertFalse(rounds.accept(second).isPresent());
        assertFalse(rounds.accept(page("other", 1, 0, 2)).isPresent());

        assertEquals(Optional.of(ModerationStateEvent.newBuilder().setSourceInstanceId("proxy").setEpoch("e").setRevision(1)
                .addFrozen(first.getFrozen(0)).addFrozen(second.getFrozen(0)).build()), rounds.accept(first));
    }

    @Test
    void aNewerRevisionReplacesAnIncompleteRoundAndAnOlderPageDoesNot() {
        assertFalse(rounds.accept(page("proxy", 1, 0, 2)).isPresent());
        assertFalse(rounds.accept(page("proxy", 2, 1, 2)).isPresent());
        assertFalse(rounds.accept(page("proxy", 1, 1, 2)).isPresent());

        Optional<ModerationStateEvent> merged = rounds.accept(page("proxy", 2, 0, 2));

        assertEquals(2, merged.map(ModerationStateEvent::getRevision).orElse(0L));
        assertEquals(2, merged.map(ModerationStateEvent::getFrozenCount).orElse(0));
    }

    @Test
    void aRetiredSourceAndAClosedLinkForgetTheirIncompleteRounds() {
        rounds.accept(page("proxy", 1, 0, 2));
        rounds.retire("proxy");
        assertFalse(rounds.accept(page("proxy", 1, 1, 2)).isPresent());

        rounds.clear();
        assertFalse(rounds.accept(page("proxy", 1, 0, 2)).isPresent());
    }

    @Test
    void aPageOutsideItsRoundIsIgnored() {
        assertFalse(rounds.accept(page("proxy", 1, 2, 2)).isPresent());
        assertFalse(rounds.accept(page("proxy", 1, 0, ModerationPages.MAX_PAGES + 1)).isPresent());
    }

    private static ModerationStateEvent page(String source, long revision, int page, int pageCount) {
        return ModerationStateEvent.newBuilder().setSourceInstanceId(source).setEpoch("e").setRevision(revision)
                .setPage(page).setPageCount(pageCount)
                .addFrozen(FrozenPlayer.newBuilder().setMinecraftUuid(new UUID(revision, page).toString())
                        .setStaffUuid(new UUID(0, 1).toString()))
                .build();
    }
}
