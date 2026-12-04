package gg.modl.minecraft.core.command;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CommandSuggestionsTest {
    @Test
    void theTypedArgumentIsTheTextAfterTheLastSpace() {
        assertEquals("Ta", CommandSuggestions.typedArgument("punish Ta"));
        assertEquals("", CommandSuggestions.typedArgument("ban "));
        assertEquals("i", CommandSuggestions.typedArgument("modl import i"));
    }

    @Test
    void onlyCandidatesThatStartWithTheTypedTextIgnoringCaseRemain() {
        assertEquals(Arrays.asList("Target", "tom"),
                CommandSuggestions.matching(Arrays.asList("ModlOwner", "Target", "tom", "PlayerBot"), "T"));
        assertEquals(Collections.singletonList("Target"),
                CommandSuggestions.matching(Arrays.asList("ModlOwner", "Target", "tom"), "ta"));
    }

    @Test
    void nothingTypedKeepsEveryCandidate() {
        assertEquals(Arrays.asList("ModlOwner", "Target"),
                CommandSuggestions.matching(Arrays.asList("ModlOwner", "Target"), ""));
    }
}
