package gg.modl.chat.rules;

import gg.modl.chat.text.BundledResource;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EngineBehaviorTest {
    static final String PINNED = "engine-behavior.txt";

    @Test
    void theProbesCoverTheNormalizerAndEveryRuleKind() {
        assertTrue(EngineBehavior.probes().size() >= 20);
        assertTrue(EngineBehavior.digest().matches("[0-9a-f]{64}"));
        assertEquals(EngineBehavior.digest(), EngineBehavior.digest());
    }

    @Test
    void theBehaviorMatchesThePinnedRecord() {
        assertEquals(pinned(), EngineBehavior.record(), "The engine behavior changed. When matching changed, raise EngineBehavior.VERSION "
                + "(every installation's rule fingerprint changes with it); when only the probes changed, keep the version. "
                + "Then write the new record to " + PINNED);
    }

    private static String pinned() {
        return new String(BundledResource.bytes(EngineBehaviorTest.class, PINNED), StandardCharsets.UTF_8).trim();
    }
}
