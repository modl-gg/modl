package gg.modl.chat.rules;

import gg.modl.proto.modl.v1.LiveMatchMode;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveTermList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.Collections;

import static gg.modl.chat.rules.TestRules.compile;
import static gg.modl.chat.rules.TestRules.evaluate;
import static gg.modl.chat.rules.TestRules.terms;
import static gg.modl.chat.rules.TestRules.withTerms;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TermRulesTest {
    @ParameterizedTest
    @CsvSource({
            "LIVE_MATCH_MODE_WHOLE_WORD, you are a jerk, true",
            "LIVE_MATCH_MODE_WHOLE_WORD, jerks everywhere, false",
            "LIVE_MATCH_MODE_WHOLE_WORD, what a jerk!, true",
            "LIVE_MATCH_MODE_ANYWHERE, superjerkish, true",
            "LIVE_MATCH_MODE_PREFIX, jerkface, true",
            "LIVE_MATCH_MODE_PREFIX, bigjerk, false",
            "LIVE_MATCH_MODE_SUFFIX, bigjerk, true",
            "LIVE_MATCH_MODE_SUFFIX, jerkface, false",
    })
    void matchModesRespectWordBoundaries(LiveMatchMode mode, String message, boolean blocked) {
        ChatRuleEngine engine = compile(withTerms(terms("insults", mode, LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "jerk")));

        assertEquals(blocked, evaluate(engine, message).blocks(), message);
    }

    @Test
    void obfuscatedSpellingsMatchTheNormalizedTerm() {
        ChatRuleEngine engine = compile(withTerms(terms("insults", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD,
                LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "idiot")));

        for (String message : Arrays.asList("IDIOT", "1d10t", "i d i o t", "i.d.i.o.t", "\u0131diot", "idi\u200bot",
                "\uff49\uff44\uff49\uff4f\uff54", "idiooooot", "\u0456diot")) {
            assertTrue(evaluate(engine, message).blocks(), message);
        }
    }

    @Test
    void aHangulTermMatchesItsDecomposedAndHalfwidthSpellings() {
        ChatRuleEngine engine = compile(withTerms(terms("insults", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD,
                LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "\ubc14\ubcf4")));

        for (String message : Arrays.asList("\ubc14\ubcf4", "\u1107\u1161\u1107\u1169", "\uffb2\uffc2\uffb2\uffcc",
                "\u1107\u0301\u1161\ubcf4")) {
            assertTrue(evaluate(engine, message).blocks(), message);
        }
    }

    @Test
    void doubledLettersInATermMustStayDoubled() {
        ChatRuleEngine engine = compile(withTerms(terms("names", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD,
                LiveRuleAction.LIVE_RULE_ACTION_FLAG, "nigger")));

        assertEquals(RuleAction.FLAG, evaluate(engine, "n1gg3r").action());
        assertEquals(RuleAction.FLAG, evaluate(engine, "niggggger").action());
        assertEquals(RuleAction.NONE, evaluate(engine, "the niger river").action());
    }

    @Test
    void wholeScriptCyrillicIsNotFoldedOntoLatinTerms() {
        ChatRuleEngine engine = compile(withTerms(terms("words", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD,
                LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "cpace", "xye")));

        assertFalse(evaluate(engine, "\u0441\u0440\u0430\u0441\u0435").blocks());
        assertFalse(evaluate(engine, "\u0445\u0443\u0435").blocks());
        assertTrue(evaluate(engine, "c\u0440ace").blocks());
    }

    @Test
    void marksThatCarryMeaningKeepWordsApart() {
        ChatRuleEngine engine = compile(withTerms(terms("words", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD,
                LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "\u3070\u304b", "\u0915\u093e\u0932\u093e")));

        assertTrue(evaluate(engine, "\u3070\u304b").blocks());
        assertFalse(evaluate(engine, "\u306f\u304b").blocks());
        assertTrue(evaluate(engine, "\u0915\u093e\u0932\u093e").blocks());
        assertFalse(evaluate(engine, "\u0915\u094b\u0932\u093e").blocks());
        assertFalse(evaluate(engine, "\u0915 \u0932").blocks());
    }

    @Test
    void decorativeMarksDoNotSplitWordsOfScriptsThatKeepTheirMarks() {
        ChatRuleEngine engine = compile(withTerms(terms("words", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD,
                LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "\u3070\u304b", "\u0915\u093e\u0932\u093e", "\u0e04\u0e27\u0e22")));

        for (String message : Arrays.asList("\u3070\u0334\u304b", "\u3070\u0301\u304b\u0301", "\u0915\u093e\u0332\u0932\u093e",
                "\u0e04\u0334\u0e27\u0e22")) {
            assertTrue(evaluate(engine, message).blocks(), message);
        }
        assertFalse(evaluate(engine, "\u306f\u0334\u304b").blocks());
    }

    @Test
    void excludedPrecompositionsMatchTheirNormalForm() {
        ChatRuleEngine precomposed = compile(withTerms(terms("words", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD,
                LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "\u0958\u093e\u0932")));
        ChatRuleEngine normalForm = compile(withTerms(terms("words", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD,
                LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "\u0915\u093c\u093e\u0932")));

        assertTrue(evaluate(precomposed, "\u0915\u093c\u093e\u0932").blocks());
        assertTrue(evaluate(normalForm, "\u0958\u093e\u0932").blocks());
        assertFalse(evaluate(normalForm, "\u0915\u093e\u0932").blocks());
    }

    @Test
    void halfWidthAndDecomposedKanaMatchTheirPrecomposedForm() {
        ChatRuleEngine fullWidth = compile(withTerms(terms("words", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD,
                LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "\u30ac\u30a4\u30b8\u30f3", "\u3070\u304b")));
        ChatRuleEngine halfWidth = compile(withTerms(terms("words", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD,
                LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "\uff76\uff9e\uff72\uff7c\uff9e\uff9d")));

        assertTrue(evaluate(fullWidth, "\uff76\uff9e\uff72\uff7c\uff9e\uff9d").blocks());
        assertTrue(evaluate(fullWidth, "\u306f\u3099\u304b").blocks());
        assertTrue(evaluate(halfWidth, "\u30ac\u30a4\u30b8\u30f3").blocks());
        assertFalse(evaluate(fullWidth, "\uff76\uff72\uff7c\uff9d").blocks());
        assertFalse(evaluate(fullWidth, "\u306f\u304b").blocks());
    }

    @Test
    void aMentionIsNotALeetSpelling() {
        ChatRuleEngine engine = compile(withTerms(terms("words", LiveMatchMode.LIVE_MATCH_MODE_PREFIX,
                LiveRuleAction.LIVE_RULE_ACTION_FLAG, "abo")));

        assertEquals(RuleAction.NONE, evaluate(engine, "@bobby hi").action());
        assertEquals(RuleAction.FLAG, evaluate(engine, "abo").action());
    }

    @Test
    void allowTermsProtectTheWordsThatContainADeniedTerm() {
        LiveRules rules = LiveRules.newBuilder()
                .addTermLists(terms("anatomy", LiveMatchMode.LIVE_MATCH_MODE_ANYWHERE, LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "cunt", "ass"))
                .addAllAllowTerms(Arrays.asList("Scunthorpe", "class", "assassin"))
                .build();
        ChatRuleEngine engine = compile(rules);

        assertFalse(evaluate(engine, "I live in Scunthorpe").blocks());
        assertFalse(evaluate(engine, "first class assassin").blocks());
        assertTrue(evaluate(engine, "what an ass").blocks());
        assertTrue(evaluate(engine, "scunthorpe is full of cunts").blocks());
    }

    @Test
    void eachListHitsOnceWithItsActionAndTarget() {
        LiveTermList mild = LiveTermList.newBuilder().setId("mild").setMatchMode(LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD)
                .setAction(LiveRuleAction.LIVE_RULE_ACTION_WARN).setOutcomeTarget("chat-abuse").addTerms("dang").addTerms("darn").build();
        LiveTermList severe = terms("severe", LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD, LiveRuleAction.LIVE_RULE_ACTION_FLAG, "heck");
        ChatRuleEngine engine = compile(withTerms(mild, severe));

        RuleVerdict verdict = evaluate(engine, "dang darn dang heck");

        assertEquals(Arrays.asList("term:mild", "term:severe"), verdict.loggedHitIds());
        assertEquals(RuleAction.WARN, verdict.action());
        assertEquals("chat-abuse", verdict.outcomeTarget());
    }

    @Test
    void offListsAreValidatedButNeverHit() {
        ChatRuleEngine engine = compile(withTerms(terms("off", LiveMatchMode.LIVE_MATCH_MODE_ANYWHERE, LiveRuleAction.LIVE_RULE_ACTION_OFF, "word")));

        RuleVerdict verdict = evaluate(engine, "word");

        assertEquals(RuleAction.NONE, verdict.action());
        assertTrue(verdict.hits().isEmpty());
        assertNull(verdict.outcomeTarget());
    }

    @Test
    void anEmptyRuleSetAllowsEverything() {
        ChatRuleEngine engine = compile(LiveRules.getDefaultInstance());

        assertEquals(Collections.emptyList(), evaluate(engine, "anything at all").hits());
    }
}
