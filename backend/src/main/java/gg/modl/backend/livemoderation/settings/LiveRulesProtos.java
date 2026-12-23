package gg.modl.backend.livemoderation.settings;

import gg.modl.chat.rules.MatchMode;
import gg.modl.chat.rules.RuleAction;
import gg.modl.proto.modl.v1.LiveHeuristic;
import gg.modl.proto.modl.v1.LiveHeuristics;
import gg.modl.proto.modl.v1.LiveMatchMode;
import gg.modl.proto.modl.v1.LiveRegexRule;
import gg.modl.proto.modl.v1.LiveRuleAction;
import gg.modl.proto.modl.v1.LiveRules;
import gg.modl.proto.modl.v1.LiveTermList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class LiveRulesProtos {
    private LiveRulesProtos() {
    }

    public static LiveRules toProto(LiveRuleDocument rules) {
        LiveRules.Builder proto = LiveRules.newBuilder()
            .addAllAllowTerms(rules.allowTerms())
            .setHeuristics(toProto(rules.heuristics()));
        rules.termLists().forEach(list -> {
            LiveTermList.Builder term = LiveTermList.newBuilder()
                .setId(list.id())
                .setMatchMode(toProto(list.matchMode()))
                .setAction(toProto(list.action()))
                .addAllTerms(list.terms());
            if (list.outcomeTarget() != null) {
                term.setOutcomeTarget(list.outcomeTarget());
            }
            proto.addTermLists(term);
        });
        rules.regexRules().forEach(rule -> {
            LiveRegexRule.Builder regex = LiveRegexRule.newBuilder()
                .setId(rule.id())
                .setPattern(rule.pattern())
                .setAction(toProto(rule.action()));
            if (rule.outcomeTarget() != null) {
                regex.setOutcomeTarget(rule.outcomeTarget());
            }
            proto.addRegexRules(regex);
        });
        return proto.build();
    }

    public static LiveRuleDocument fromProto(LiveRules proto) {
        return new LiveRuleDocument(
            proto.getTermListsList().stream()
                .map(list -> new LiveRuleDocument.TermList(list.getId(), fromProto(list.getMatchMode()), fromProto(list.getAction()),
                    outcomeTarget(list.hasOutcomeTarget(), list.getOutcomeTarget()), List.copyOf(list.getTermsList())))
                .toList(),
            List.copyOf(proto.getAllowTermsList()),
            proto.getRegexRulesList().stream()
                .map(rule -> new LiveRuleDocument.RegexRule(rule.getId(), rule.getPattern(), fromProto(rule.getAction()),
                    outcomeTarget(rule.hasOutcomeTarget(), rule.getOutcomeTarget())))
                .toList(),
            fromProto(proto.getHeuristics()));
    }

    private static LiveHeuristics toProto(LiveRuleDocument.Heuristics heuristics) {
        return LiveHeuristics.newBuilder()
            .setMessageRate(toProto(heuristics.messageRate()))
            .setRepetition(toProto(heuristics.repetition()))
            .setSimilarity(toProto(heuristics.similarity()))
            .setCaps(toProto(heuristics.caps()))
            .setLinks(toProto(heuristics.links()))
            .setIpAddresses(toProto(heuristics.ipAddresses()))
            .setNewAccounts(toProto(heuristics.newAccounts()))
            .addAllLinkAllowlist(heuristics.linkAllowlist())
            .build();
    }

    private static LiveRuleDocument.Heuristics fromProto(LiveHeuristics proto) {
        LiveRuleDocument.Heuristics defaults = LiveRuleDocument.Heuristics.DEFAULTS;
        return new LiveRuleDocument.Heuristics(
            proto.hasMessageRate() ? fromProto(proto.getMessageRate()) : defaults.messageRate(),
            proto.hasRepetition() ? fromProto(proto.getRepetition()) : defaults.repetition(),
            proto.hasSimilarity() ? fromProto(proto.getSimilarity()) : defaults.similarity(),
            proto.hasCaps() ? fromProto(proto.getCaps()) : defaults.caps(),
            proto.hasLinks() ? fromProto(proto.getLinks()) : defaults.links(),
            proto.hasIpAddresses() ? fromProto(proto.getIpAddresses()) : defaults.ipAddresses(),
            proto.hasNewAccounts() ? fromProto(proto.getNewAccounts()) : defaults.newAccounts(),
            List.copyOf(proto.getLinkAllowlistList()));
    }

    private static LiveHeuristic toProto(LiveRuleDocument.Heuristic heuristic) {
        return LiveHeuristic.newBuilder()
            .setAction(toProto(heuristic.action()))
            .setThreshold(heuristic.threshold())
            .setWindowSeconds(heuristic.windowSeconds())
            .build();
    }

    private static LiveRuleDocument.Heuristic fromProto(LiveHeuristic proto) {
        return new LiveRuleDocument.Heuristic(fromProto(proto.getAction()), proto.getThreshold(), proto.getWindowSeconds());
    }

    public static LiveRuleAction toProto(RuleAction action) {
        return switch (action) {
            case NONE -> LiveRuleAction.LIVE_RULE_ACTION_OFF;
            case FLAG -> LiveRuleAction.LIVE_RULE_ACTION_FLAG;
            case WARN -> LiveRuleAction.LIVE_RULE_ACTION_WARN;
            case BLOCK -> LiveRuleAction.LIVE_RULE_ACTION_BLOCK;
        };
    }

    private static RuleAction fromProto(LiveRuleAction action) {
        return switch (action) {
            case LIVE_RULE_ACTION_FLAG -> RuleAction.FLAG;
            case LIVE_RULE_ACTION_WARN -> RuleAction.WARN;
            case LIVE_RULE_ACTION_BLOCK -> RuleAction.BLOCK;
            case LIVE_RULE_ACTION_OFF, LIVE_RULE_ACTION_UNSPECIFIED, UNRECOGNIZED ->
                RuleAction.NONE;
        };
    }

    private static LiveMatchMode toProto(MatchMode mode) {
        return switch (mode) {
            case WHOLE_WORD -> LiveMatchMode.LIVE_MATCH_MODE_WHOLE_WORD;
            case ANYWHERE -> LiveMatchMode.LIVE_MATCH_MODE_ANYWHERE;
            case PREFIX -> LiveMatchMode.LIVE_MATCH_MODE_PREFIX;
            case SUFFIX -> LiveMatchMode.LIVE_MATCH_MODE_SUFFIX;
        };
    }

    private static MatchMode fromProto(LiveMatchMode mode) {
        return switch (mode) {
            case LIVE_MATCH_MODE_ANYWHERE -> MatchMode.ANYWHERE;
            case LIVE_MATCH_MODE_PREFIX -> MatchMode.PREFIX;
            case LIVE_MATCH_MODE_SUFFIX -> MatchMode.SUFFIX;
            case LIVE_MATCH_MODE_WHOLE_WORD, LIVE_MATCH_MODE_UNSPECIFIED, UNRECOGNIZED ->
                MatchMode.WHOLE_WORD;
        };
    }

    private static @Nullable String outcomeTarget(boolean present, String value) {
        return present && !value.isBlank() ? value : null;
    }
}
