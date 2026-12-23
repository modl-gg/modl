package gg.modl.chat.rules;

import gg.modl.proto.modl.v1.LiveRegexRule;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static gg.modl.chat.rules.TestRules.compile;
import static gg.modl.chat.rules.TestRules.evaluate;
import static gg.modl.chat.rules.TestRules.regex;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegexRulesTest {
    private static final Duration LINEAR_BUDGET = Duration.ofSeconds(2);
    private static final int EVALUATIONS = 2_000;

    @Test
    void regexRulesRunOnTheFoldedText() {
        ChatRuleEngine engine = compile(LiveRules.newBuilder()
                .addRegexRules(regex("selling", "\\bsell(ing)? (accounts?|alts?)\\b", LiveRuleAction.LIVE_RULE_ACTION_WARN))
                .build());

        assertEquals(RuleAction.WARN, evaluate(engine, "SELLING  Accounts cheap").action());
        assertEquals(RuleAction.WARN, evaluate(engine, "\uff53\uff45\uff4c\uff4c alts").action());
        assertEquals(RuleAction.NONE, evaluate(engine, "seller of alternatives").action());
        assertEquals("regex:selling", evaluate(engine, "sell alt").loggedHitIds().get(0));
    }

    @Test
    void catastrophicPatternsStayLinear() {
        ChatRuleEngine engine = compile(LiveRules.newBuilder()
                .addRegexRules(regex("nested", "(a+)+b", LiveRuleAction.LIVE_RULE_ACTION_BLOCK))
                .addRegexRules(regex("alternation", "(a|aa)+c", LiveRuleAction.LIVE_RULE_ACTION_BLOCK))
                .build());
        StringBuilder hostile = new StringBuilder();
        for (int i = 0; i < RuleLimits.MAX_INPUT_LENGTH; i++) {
            hostile.append('a');
        }
        String message = hostile.toString();

        assertTimeoutPreemptively(LINEAR_BUDGET, () -> {
            for (int i = 0; i < EVALUATIONS; i++) {
                assertFalse(evaluate(engine, message).blocks());
            }
        });
        assertTrue(evaluate(engine, message.substring(1) + "b").blocks());
    }

    @Test
    void aPatternAboveTheProgramCapIsRefused() {
        LiveRules rules = LiveRules.newBuilder()
                .addRegexRules(regex("huge", "(a{0,100}){0,10}", LiveRuleAction.LIVE_RULE_ACTION_FLAG))
                .build();

        InvalidRuleSetException refused = assertThrows(InvalidRuleSetException.class, () -> RuleSetCompiler.compile(rules));

        RuleProblem problem = refused.problems().get(0);
        assertEquals(RuleProblem.Field.REGEX_RULE, problem.field());
        assertEquals(0, problem.index());
        assertEquals(RuleProblem.Reason.PROGRAM_TOO_LARGE, problem.reason());
    }

    @Test
    void theRegexRulesTogetherStayUnderTheTotalProgramCap() {
        LiveRules.Builder rules = LiveRules.newBuilder();
        for (int i = 0; i < 10; i++) {
            rules.addRegexRules(regex("wide" + i, "[a-z]{1,120}x" + i, LiveRuleAction.LIVE_RULE_ACTION_FLAG));
        }

        InvalidRuleSetException refused = assertThrows(InvalidRuleSetException.class, () -> RuleSetCompiler.compile(rules.build()));

        assertTrue(refused.problems().stream().allMatch(problem -> problem.reason() == RuleProblem.Reason.PROGRAM_TOO_LARGE));
        assertTrue(refused.problems().get(0).index() > 0);
    }

    @Test
    void invalidAndOverlongPatternsNameTheirIndex() {
        StringBuilder overlong = new StringBuilder();
        for (int i = 0; i <= RuleLimits.MAX_PATTERN_LENGTH; i++) {
            overlong.append('x');
        }
        LiveRules rules = LiveRules.newBuilder()
                .addRegexRules(regex("fine", "fine", LiveRuleAction.LIVE_RULE_ACTION_FLAG))
                .addRegexRules(regex("broken", "(unclosed", LiveRuleAction.LIVE_RULE_ACTION_FLAG))
                .addRegexRules(regex("backref", "(a)\\1", LiveRuleAction.LIVE_RULE_ACTION_FLAG))
                .addRegexRules(regex("long", overlong.toString(), LiveRuleAction.LIVE_RULE_ACTION_FLAG))
                .build();

        InvalidRuleSetException refused = assertThrows(InvalidRuleSetException.class, () -> RuleSetCompiler.compile(rules));

        assertEquals(3, refused.problems().size());
        assertEquals(1, refused.problems().get(0).index());
        assertEquals(RuleProblem.Reason.INVALID_PATTERN, refused.problems().get(0).reason());
        assertEquals(2, refused.problems().get(1).index());
        assertEquals(RuleProblem.Reason.INVALID_PATTERN, refused.problems().get(1).reason());
        assertEquals(3, refused.problems().get(2).index());
        assertEquals(RuleProblem.Reason.TOO_LONG, refused.problems().get(2).reason());
    }

    @Test
    void anOutcomeTargetTravelsWithTheRegexHit() {
        LiveRegexRule rule = LiveRegexRule.newBuilder().setId("ads").setPattern("join my server").setAction(LiveRuleAction.LIVE_RULE_ACTION_BLOCK)
                .setOutcomeTarget("advertising").build();
        ChatRuleEngine engine = compile(LiveRules.newBuilder().addRegexRules(rule).build());

        RuleVerdict verdict = evaluate(engine, "Join my server now");

        assertTrue(verdict.blocks());
        assertEquals("advertising", verdict.outcomeTarget());
    }
}
