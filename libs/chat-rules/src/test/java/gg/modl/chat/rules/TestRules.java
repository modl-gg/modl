package gg.modl.chat.rules;

import gg.modl.proto.modl.v1.LiveHeuristic;
import gg.modl.proto.modl.v1.LiveHeuristics;
import gg.modl.proto.modl.v1.LiveMatchMode;
import gg.modl.proto.modl.v1.LiveRegexRule;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveTermList;

import java.util.Arrays;

final class TestRules {
    static final long NOW = 1_800_000_000_000L;

    private TestRules() {
    }

    static LiveTermList terms(String id, LiveMatchMode mode, LiveRuleAction action, String... terms) {
        return LiveTermList.newBuilder().setId(id).setMatchMode(mode).setAction(action).addAllTerms(Arrays.asList(terms)).build();
    }

    static LiveRegexRule regex(String id, String pattern, LiveRuleAction action) {
        return LiveRegexRule.newBuilder().setId(id).setPattern(pattern).setAction(action).build();
    }

    static LiveHeuristic heuristic(LiveRuleAction action, int threshold, int windowSeconds) {
        return LiveHeuristic.newBuilder().setAction(action).setThreshold(threshold).setWindowSeconds(windowSeconds).build();
    }

    static LiveRules withTerms(LiveTermList... lists) {
        return LiveRules.newBuilder().addAllTermLists(Arrays.asList(lists)).build();
    }

    static LiveRules withHeuristics(LiveHeuristics heuristics) {
        return LiveRules.newBuilder().setHeuristics(heuristics).build();
    }

    static ChatRuleEngine compile(LiveRules rules) {
        try {
            return RuleSetCompiler.compile(rules);
        } catch (InvalidRuleSetException e) {
            throw new AssertionError(e.getMessage(), e);
        }
    }

    static RuleVerdict evaluate(ChatRuleEngine engine, String message) {
        return engine.evaluate(SpeakerContext.withoutHistory(NOW), message);
    }
}
