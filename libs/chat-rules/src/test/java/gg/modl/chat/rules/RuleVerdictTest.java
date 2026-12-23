package gg.modl.chat.rules;

import gg.modl.chat.text.TextNormalizer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleVerdictTest {
    @Test
    void logsAtMostEightHitsStrongestFirst() {
        List<RuleHit> hits = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            hits.add(new RuleHit(RuleKind.TERM, "flag" + i, RuleAction.FLAG, null));
        }
        hits.add(new RuleHit(RuleKind.REGEX, "warned", RuleAction.WARN, "spam"));
        for (int i = 0; i < 3; i++) {
            hits.add(new RuleHit(RuleKind.TERM, "block" + i, RuleAction.BLOCK, i == 1 ? "slurs" : null));
        }
        hits.add(new RuleHit(RuleKind.HEURISTIC, Heuristic.CAPS.id(), RuleAction.FLAG, null));

        RuleVerdict verdict = new RuleVerdict(hits, TextNormalizer.normalize("text"));

        assertEquals(RuleAction.BLOCK, verdict.action());
        assertEquals("slurs", verdict.outcomeTarget());
        assertEquals(Arrays.asList("term:block0", "term:block1", "term:block2", "regex:warned", "term:flag0", "term:flag1",
                "term:flag2", "term:flag3"), verdict.loggedHitIds());
    }

    @Test
    void loggedIdsFollowTheChatLogPattern() {
        for (Heuristic heuristic : Heuristic.values()) {
            String id = new RuleHit(RuleKind.HEURISTIC, heuristic.id(), RuleAction.FLAG, null).loggedId();
            assertTrue(id.matches("^(term|regex|heuristic):[A-Za-z0-9_-]{1,36}$"), id);
        }
    }

    @Test
    void anEmptyVerdictAllows() {
        RuleVerdict verdict = new RuleVerdict(new ArrayList<>(), TextNormalizer.normalize("hello"));

        assertEquals(RuleAction.NONE, verdict.action());
        assertEquals(0, verdict.loggedHitIds().size());
        assertEquals("hello", verdict.normalized().words());
    }
}
