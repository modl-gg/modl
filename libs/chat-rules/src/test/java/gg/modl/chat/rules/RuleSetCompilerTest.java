package gg.modl.chat.rules;

import gg.modl.proto.modl.v1.LiveHeuristics;
import gg.modl.proto.modl.v1.LiveMatchMode;
import gg.modl.proto.modl.v1.LiveRegexRule;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveTermList;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static gg.modl.chat.rules.TestRules.compile;
import static gg.modl.chat.rules.TestRules.heuristic;
import static gg.modl.chat.rules.TestRules.terms;
import static gg.modl.chat.rules.TestRules.withHeuristics;
import static gg.modl.chat.rules.TestRules.withTerms;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleSetCompilerTest {
    private static final LiveMatchMode WHOLE_WORD = LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD;
    private static final LiveRuleAction FLAG = LiveRuleAction.LIVE_RULE_ACTION_FLAG;

    @Test
    void moreThanAThousandTermsAcrossListsIsRefused() {
        LiveRules.Builder rules = LiveRules.newBuilder();
        for (int list = 0; list < 3; list++) {
            LiveTermList.Builder terms = LiveTermList.newBuilder().setId("list" + list).setMatchMode(WHOLE_WORD).setAction(FLAG);
            for (int term = 0; term < 334; term++) {
                terms.addTerms("term" + list + "x" + term);
            }
            rules.addTermLists(terms);
        }

        List<RuleProblem> problems = problems(rules.build());

        assertEquals(1, problems.size());
        assertEquals(RuleProblem.Field.TERM, problems.get(0).field());
        assertEquals(RuleProblem.Reason.TOO_MANY, problems.get(0).reason());
    }

    @Test
    void exactlyAThousandTermsCompile() {
        LiveTermList.Builder terms = LiveTermList.newBuilder().setId("all").setMatchMode(WHOLE_WORD).setAction(FLAG);
        for (int term = 0; term < RuleLimits.MAX_TERMS; term++) {
            terms.addTerms("term" + term);
        }

        compile(LiveRules.newBuilder().addTermLists(terms).build());
    }

    @Test
    void termListProblemsNameTheListAndTheTerm() {
        StringBuilder overlong = new StringBuilder();
        for (int i = 0; i <= RuleLimits.MAX_TERM_LENGTH; i++) {
            overlong.append('x');
        }
        LiveRules rules = withTerms(
                terms("bad id!", WHOLE_WORD, FLAG, "a"),
                terms("same", WHOLE_WORD, FLAG, "b"),
                terms("same", WHOLE_WORD, FLAG, "c"),
                LiveTermList.newBuilder().setId("noaction").setMatchMode(WHOLE_WORD).addTerms("d").build(),
                LiveTermList.newBuilder().setId("nomode").setAction(FLAG).addTerms("e").build(),
                terms("items", WHOLE_WORD, FLAG, "fine", "!!!", overlong.toString()));

        List<RuleProblem> problems = problems(rules);

        assertProblem(problems.get(0), RuleProblem.Field.TERM_LIST, 0, RuleProblem.NO_INDEX, RuleProblem.Reason.INVALID_ID);
        assertProblem(problems.get(1), RuleProblem.Field.TERM_LIST, 2, RuleProblem.NO_INDEX, RuleProblem.Reason.DUPLICATE_ID);
        assertProblem(problems.get(2), RuleProblem.Field.TERM_LIST, 3, RuleProblem.NO_INDEX, RuleProblem.Reason.MISSING_ACTION);
        assertProblem(problems.get(3), RuleProblem.Field.TERM_LIST, 4, RuleProblem.NO_INDEX, RuleProblem.Reason.MISSING_MATCH_MODE);
        assertProblem(problems.get(4), RuleProblem.Field.TERM, 5, 1, RuleProblem.Reason.EMPTY_AFTER_NORMALIZATION);
        assertProblem(problems.get(5), RuleProblem.Field.TERM, 5, 2, RuleProblem.Reason.TOO_LONG);
        assertEquals(6, problems.size());
    }

    @Test
    void countLimitsAreEnforced() {
        LiveRules.Builder rules = LiveRules.newBuilder();
        for (int list = 0; list <= RuleLimits.MAX_TERM_LISTS; list++) {
            rules.addTermLists(terms("list" + list, WHOLE_WORD, FLAG, "word"));
        }
        for (int term = 0; term <= RuleLimits.MAX_ALLOW_TERMS; term++) {
            rules.addAllowTerms("allowed" + term);
        }
        for (int rule = 0; rule <= RuleLimits.MAX_REGEX_RULES; rule++) {
            rules.addRegexRules(LiveRegexRule.newBuilder().setId("regex" + rule).setPattern("x").setAction(FLAG));
        }
        LiveHeuristics.Builder heuristics = LiveHeuristics.newBuilder();
        for (int host = 0; host <= RuleLimits.MAX_ALLOWED_HOSTS; host++) {
            heuristics.addLinkAllowlist("host" + host + ".example");
        }
        rules.setHeuristics(heuristics);

        List<RuleProblem> problems = problems(rules.build());

        assertEquals(4, problems.size());
        assertProblem(problems.get(0), RuleProblem.Field.TERM_LIST, RuleProblem.NO_INDEX, RuleProblem.NO_INDEX, RuleProblem.Reason.TOO_MANY);
        assertProblem(problems.get(1), RuleProblem.Field.ALLOW_TERM, RuleProblem.NO_INDEX, RuleProblem.NO_INDEX, RuleProblem.Reason.TOO_MANY);
        assertProblem(problems.get(2), RuleProblem.Field.REGEX_RULE, RuleProblem.NO_INDEX, RuleProblem.NO_INDEX, RuleProblem.Reason.TOO_MANY);
        assertProblem(problems.get(3), RuleProblem.Field.ALLOWED_HOST, RuleProblem.NO_INDEX, RuleProblem.NO_INDEX, RuleProblem.Reason.TOO_MANY);
    }

    @Test
    void heuristicBoundsAreChecked() {
        LiveHeuristics heuristics = LiveHeuristics.newBuilder()
                .setMessageRate(heuristic(FLAG, 1, 10))
                .setRepetition(heuristic(FLAG, 3, 0))
                .setCaps(heuristic(FLAG, 101, 0))
                .setNewAccounts(LiveHeuristics.getDefaultInstance().getNewAccounts().toBuilder().setThreshold(24).build())
                .setLinks(heuristic(LiveRuleAction.LIVE_RULE_ACTION_OFF, 0, 0))
                .build();

        List<RuleProblem> problems = problems(withHeuristics(heuristics));

        assertEquals(4, problems.size());
        assertHeuristicProblem(problems.get(0), Heuristic.MESSAGE_RATE, RuleProblem.Reason.THRESHOLD_OUT_OF_RANGE);
        assertHeuristicProblem(problems.get(1), Heuristic.REPETITION, RuleProblem.Reason.WINDOW_OUT_OF_RANGE);
        assertHeuristicProblem(problems.get(2), Heuristic.CAPS, RuleProblem.Reason.THRESHOLD_OUT_OF_RANGE);
        assertHeuristicProblem(problems.get(3), Heuristic.NEW_ACCOUNTS, RuleProblem.Reason.MISSING_ACTION);
    }

    @Test
    void allowedHostsMustBeHostNames() {
        LiveHeuristics heuristics = LiveHeuristics.newBuilder()
                .addLinkAllowlist("Example.COM")
                .addLinkAllowlist("not a host")
                .addLinkAllowlist("localhost")
                .addLinkAllowlist("https://example.org/path")
                .build();

        List<RuleProblem> problems = problems(withHeuristics(heuristics));

        assertEquals(3, problems.size());
        assertProblem(problems.get(0), RuleProblem.Field.ALLOWED_HOST, 1, RuleProblem.NO_INDEX, RuleProblem.Reason.INVALID_HOST);
        assertProblem(problems.get(1), RuleProblem.Field.ALLOWED_HOST, 2, RuleProblem.NO_INDEX, RuleProblem.Reason.INVALID_HOST);
        assertProblem(problems.get(2), RuleProblem.Field.ALLOWED_HOST, 3, RuleProblem.NO_INDEX, RuleProblem.Reason.INVALID_HOST);
    }

    @Test
    void outcomeTargetsAreBoundedAndAnEmptyOneMeansNone() {
        StringBuilder overlong = new StringBuilder();
        for (int i = 0; i <= RuleLimits.MAX_OUTCOME_TARGET_LENGTH; i++) {
            overlong.append('t');
        }
        LiveTermList empty = terms("empty", WHOLE_WORD, LiveRuleAction.LIVE_RULE_ACTION_BLOCK, "word").toBuilder().setOutcomeTarget("").build();
        LiveTermList tooLong = terms("long", WHOLE_WORD, FLAG, "other").toBuilder().setOutcomeTarget(overlong.toString()).build();

        List<RuleProblem> problems = problems(withTerms(empty, tooLong));
        ChatRuleEngine engine = compile(withTerms(empty));

        assertEquals(1, problems.size());
        assertProblem(problems.get(0), RuleProblem.Field.TERM_LIST, 1, RuleProblem.NO_INDEX, RuleProblem.Reason.TOO_LONG);
        assertNull(TestRules.evaluate(engine, "word").outcomeTarget());
    }

    @Test
    void theFingerprintFollowsWhatTheRulesDoNotHowTheyAreWritten() {
        ChatRuleEngine first = compile(withTerms(terms("words", WHOLE_WORD, FLAG, "alpha", "beta")));
        ChatRuleEngine reordered = compile(withTerms(terms("words", WHOLE_WORD, FLAG, "BETA", "alpha", "Alpha")));
        ChatRuleEngine changedAction = compile(withTerms(terms("words", WHOLE_WORD, LiveRuleAction.LIVE_RULE_ACTION_WARN, "alpha", "beta")));
        ChatRuleEngine changedTerm = compile(withTerms(terms("words", WHOLE_WORD, FLAG, "alpha", "betta")));

        assertEquals(first.fingerprint(), reordered.fingerprint());
        assertEquals(first.fingerprint(), compile(withTerms(terms("words", WHOLE_WORD, FLAG, "alpha", "beta"))).fingerprint());
        assertNotEquals(first.fingerprint(), changedAction.fingerprint());
        assertNotEquals(first.fingerprint(), changedTerm.fingerprint());
        assertTrue(first.fingerprint().matches("[0-9a-f]{64}"));
    }

    @Test
    void unusedHeuristicValuesDoNotMoveTheFingerprint() {
        ChatRuleEngine plain = compile(withHeuristics(LiveHeuristics.newBuilder().setLinks(heuristic(FLAG, 0, 0)).setCaps(heuristic(FLAG, 70, 0)).build()));
        ChatRuleEngine noisy = compile(withHeuristics(LiveHeuristics.newBuilder().setLinks(heuristic(FLAG, 900, 3000)).setCaps(heuristic(FLAG, 70, 600)).build()));
        ChatRuleEngine changedThreshold = compile(withHeuristics(LiveHeuristics.newBuilder().setLinks(heuristic(FLAG, 0, 0)).setCaps(heuristic(FLAG, 80, 0)).build()));

        assertEquals(plain.fingerprint(), noisy.fingerprint());
        assertNotEquals(plain.fingerprint(), changedThreshold.fingerprint());
    }

    @Test
    void lengthsCountCodePointsLikeTheWireRules() {
        StringBuilder bold = new StringBuilder();
        for (int i = 0; i < RuleLimits.MAX_TERM_LENGTH; i++) {
            bold.appendCodePoint(0x1D41A + i % 26);
        }

        compile(withTerms(terms("bold", WHOLE_WORD, FLAG, bold.toString())));
        List<RuleProblem> problems = problems(withTerms(terms("bold", WHOLE_WORD, FLAG, bold.appendCodePoint(0x1D41A).toString())));
        assertProblem(problems.get(0), RuleProblem.Field.TERM, 0, 0, RuleProblem.Reason.TOO_LONG);
    }

    private static List<RuleProblem> problems(LiveRules rules) {
        return new ArrayList<>(assertThrows(InvalidRuleSetException.class, () -> RuleSetCompiler.compile(rules)).problems());
    }

    private static void assertProblem(RuleProblem problem, RuleProblem.Field field, int index, int itemIndex, RuleProblem.Reason reason) {
        assertEquals(field, problem.field(), problem.toString());
        assertEquals(index, problem.index(), problem.toString());
        assertEquals(itemIndex, problem.itemIndex(), problem.toString());
        assertEquals(reason, problem.reason(), problem.toString());
    }

    private static void assertHeuristicProblem(RuleProblem problem, Heuristic heuristic, RuleProblem.Reason reason) {
        assertEquals(RuleProblem.Field.HEURISTIC, problem.field(), problem.toString());
        assertEquals(heuristic, problem.heuristic(), problem.toString());
        assertEquals(reason, problem.reason(), problem.toString());
    }
}
