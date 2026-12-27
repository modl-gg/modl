package gg.modl.chat.vectors;

import gg.modl.chat.rules.RuleDataVersions;
import gg.modl.chat.text.Sha256;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EngineBehaviorTest {
    private static final String FROZEN_PROBES_SHA256 = "ef3e843381b3b87e7790c31cba250cf99c2b57e3804f0e2d36506ed4dee587da";

    @Test
    void theProbesCoverTheNormalizerAndEveryRuleKind() {
        assertTrue(EngineBehavior.probes().size() >= 20);
        assertTrue(EngineBehavior.digest().matches("[0-9a-f]{64}"));
        assertEquals(EngineBehavior.digest(), EngineBehavior.digest());
    }

    @Test
    void theProbesAreFrozen() {
        assertEquals(FROZEN_PROBES_SHA256, Sha256.hex(EngineBehavior.probeBytes()), EngineBehavior.PROBES + " is frozen, because its behavior digest "
                + "is part of every rule fingerprint; probe new behavior in a new probe file instead");
    }

    @Test
    void theBehaviorMatchesThePinnedRecord() {
        assertEquals(RuleDataVersions.behaviorRecord(), EngineBehavior.record(), "The engine behavior changed, so every installation's rule "
                + "fingerprint changes with it. Write the new record to " + RuleDataVersions.BEHAVIOR_RECORD);
    }
}
