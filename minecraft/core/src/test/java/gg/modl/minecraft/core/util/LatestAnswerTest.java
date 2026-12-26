package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LatestAnswerTest {
    private final LatestAnswer answers = new LatestAnswer();
    private final List<String> applied = new ArrayList<>();

    @Test
    void anAnswerToAnOlderRequestIsDropped() {
        long older = answers.begin();
        long newer = answers.begin();

        assertTrue(answers.applyIfNewest(newer, () -> applied.add("newer")));
        assertFalse(answers.applyIfNewest(older, () -> applied.add("older")));

        assertEquals(Collections.singletonList("newer"), applied);
    }

    @Test
    void eachRequestThatIsStillTheNewestIsApplied() {
        assertTrue(answers.applyIfNewest(answers.begin(), () -> applied.add("first")));
        assertTrue(answers.applyIfNewest(answers.begin(), () -> applied.add("second")));

        assertEquals(Arrays.asList("first", "second"), applied);
    }
}
