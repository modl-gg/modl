package gg.modl.minecraft.core.chat.live;

import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.rules.InvalidRuleSetException;
import gg.modl.chat.rules.RuleSetCompiler;
import gg.modl.proto.modl.v1.LiveHeuristic;
import gg.modl.proto.modl.v1.LiveHeuristics;
import gg.modl.proto.modl.v1.LiveMatchMode;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveTermList;

import java.util.Arrays;

public final class LiveRuleSets {
    private LiveRuleSets() {
    }

    public static LiveRules rules(String listId, LiveRuleAction action, String... terms) {
        return LiveRules.newBuilder().addTermLists(LiveTermList.newBuilder().setId(listId)
                .setMatchMode(LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD).setAction(action).addAllTerms(Arrays.asList(terms))).build();
    }

    public static ChatRuleEngine terms(String listId, LiveRuleAction action, String... terms) {
        return compiled(rules(listId, action, terms));
    }

    public static ChatRuleEngine flaggedTermsBlockedForNewAccounts(int hours, String... terms) {
        return compiled(rules("watch", LiveRuleAction.LIVE_RULE_ACTION_FLAG, terms).toBuilder()
                .setHeuristics(LiveHeuristics.newBuilder().setNewAccounts(LiveHeuristic.newBuilder()
                        .setAction(LiveRuleAction.LIVE_RULE_ACTION_BLOCK).setThreshold(hours)))
                .build());
    }

    private static ChatRuleEngine compiled(LiveRules rules) {
        try {
            return RuleSetCompiler.compile(rules);
        } catch (InvalidRuleSetException invalid) {
            throw new IllegalStateException(invalid);
        }
    }
}
