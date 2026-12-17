package gg.modl.minecraft.modded.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScopedTest {
    private final Scoped<String> awarding = new Scoped<>();

    @Test
    void holdsTheValueOnlyWhileTheActionRuns() {
        assertTrue(awarding.during("modltester", () -> "modltester".equals(awarding.current())));

        assertNull(awarding.current());
    }

    @Test
    void aFailingActionDoesNotLeaveItsValueBehind() {
        assertThrows(IllegalStateException.class, () -> awarding.during("modltester", () -> {
            throw new IllegalStateException("award failed");
        }));

        assertNull(awarding.current());
    }

    @Test
    void aNestedActionRestoresTheOuterValue() {
        assertTrue(awarding.during("outer", () -> {
            awarding.during("inner", () -> true);
            assertEquals("outer", awarding.current());
            return true;
        }));
    }
}
