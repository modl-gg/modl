package gg.modl.minecraft.core.chat.live;

import gg.modl.chat.rules.RuleAction;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveChatRulesTest {
    private final LiveChatRules rules = new LiveChatRules();
    private final UUID speaker = UUID.randomUUID();

    @Test
    void heldHitsAreTakenOnce() {
        rules.hold(speaker, "so rude", Collections.singletonList("term:rude"));

        assertEquals(Collections.singletonList("term:rude"), rules.takeHeld(speaker, "so rude"));
        assertTrue(rules.takeHeld(speaker, "so rude").isEmpty());
    }

    @Test
    void aCleanMessageReplacesHeldHits() {
        rules.hold(speaker, "so rude", Collections.singletonList("term:rude"));
        rules.hold(speaker, "so rude", Collections.<String>emptyList());

        assertTrue(rules.takeHeld(speaker, "so rude").isEmpty());
    }

    @Test
    void forgettingASpeakerDropsTheirHeldHits() {
        rules.hold(speaker, "so rude", Collections.singletonList("term:rude"));
        rules.forget(speaker);

        assertTrue(rules.takeHeld(speaker, "so rude").isEmpty());
    }

    @Test
    void aSpeakerFirstSeenWithinTheNewAccountWindowIsHeldToTheStricterAction() {
        rules.use("r1", LiveRuleSets.flaggedTermsBlockedForNewAccounts(24, "scam"));
        rules.joined(speaker, System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(5));

        assertEquals(RuleAction.BLOCK, rules.evaluate(speaker, "free scam").action());
    }

    @Test
    void anOlderSpeakerOrOneWithoutAKnownAgeKeepsTheFlag() {
        rules.use("r1", LiveRuleSets.flaggedTermsBlockedForNewAccounts(24, "scam"));
        UUID unknown = UUID.randomUUID();
        rules.joined(speaker, System.currentTimeMillis() - TimeUnit.DAYS.toMillis(3));

        assertEquals(RuleAction.FLAG, rules.evaluate(speaker, "free scam").action());
        assertEquals(RuleAction.FLAG, rules.evaluate(unknown, "free scam").action());
    }

    @Test
    void aJoinWithAnUnknownAgeDropsAnEarlierAge() {
        rules.use("r1", LiveRuleSets.flaggedTermsBlockedForNewAccounts(24, "scam"));
        rules.joined(speaker, System.currentTimeMillis());
        rules.joined(speaker, null);

        assertEquals(RuleAction.FLAG, rules.evaluate(speaker, "free scam").action());
    }

    @Test
    void forgettingASpeakerDropsTheirAccountAge() {
        rules.use("r1", LiveRuleSets.flaggedTermsBlockedForNewAccounts(24, "scam"));
        rules.joined(speaker, System.currentTimeMillis());
        rules.forget(speaker);

        assertEquals(RuleAction.FLAG, rules.evaluate(speaker, "free scam").action());
    }
}
