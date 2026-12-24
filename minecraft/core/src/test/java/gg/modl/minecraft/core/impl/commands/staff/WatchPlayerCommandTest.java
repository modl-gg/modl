package gg.modl.minecraft.core.impl.commands.staff;

import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WatchPlayerCommandTest {
    private static final String EMOJI = "\uD83D\uDE00";

    @Test
    void theReasonLimitCountsCharactersLikeTheBackendAndNotTheirUtf16Units() {
        assertTrue(WatchPlayerCommand.withinReasonLimit(repeated(WatchPlayerCommand.MAX_REASON_LENGTH)));
        assertFalse(WatchPlayerCommand.withinReasonLimit(repeated(WatchPlayerCommand.MAX_REASON_LENGTH + 1)));
    }

    private static String repeated(int count) {
        return String.join("", Collections.nCopies(count, EMOJI));
    }
}
