package gg.modl.minecraft.core.chat.live;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveChatRulesTest {
    private final LiveChatRules rules = new LiveChatRules();
    private final UUID speaker = UUID.randomUUID();

    @Test
    void heldHitsAreTakenOnce() {
        rules.hold(speaker, Collections.singletonList("term:rude"));

        assertEquals(Collections.singletonList("term:rude"), rules.takeHeld(speaker));
        assertTrue(rules.takeHeld(speaker).isEmpty());
    }

    @Test
    void aCleanMessageReplacesHeldHits() {
        rules.hold(speaker, Collections.singletonList("term:rude"));
        rules.hold(speaker, Collections.<String>emptyList());

        assertTrue(rules.takeHeld(speaker).isEmpty());
    }

    @Test
    void forgettingASpeakerDropsTheirHeldHits() {
        rules.hold(speaker, Collections.singletonList("term:rude"));
        rules.forget(speaker);

        assertTrue(rules.takeHeld(speaker).isEmpty());
    }
}
