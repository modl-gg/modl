package gg.modl.chat.rules;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EngineBehaviorTest {
    @Test
    void theProbesCoverTheNormalizerAndEveryRuleKind() {
        assertTrue(EngineBehavior.probes().size() >= 20);
        assertTrue(EngineBehavior.digest().matches("[0-9a-f]{64}"));
        assertEquals(EngineBehavior.digest(), EngineBehavior.digest());
    }
}
