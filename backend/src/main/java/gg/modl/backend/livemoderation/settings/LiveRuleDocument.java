package gg.modl.backend.livemoderation.settings;

import gg.modl.chat.rules.MatchMode;
import gg.modl.chat.rules.RuleAction;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record LiveRuleDocument(
    List<TermList> termLists,
    List<String> allowTerms,
    List<RegexRule> regexRules,
    Heuristics heuristics
) {
    public static final LiveRuleDocument DEFAULTS = new LiveRuleDocument(List.of(), List.of(), List.of(), Heuristics.DEFAULTS);

    public LiveRuleDocument {
        termLists = termLists == null ? List.of() : List.copyOf(termLists);
        allowTerms = allowTerms == null ? List.of() : List.copyOf(allowTerms);
        regexRules = regexRules == null ? List.of() : List.copyOf(regexRules);
        heuristics = Objects.requireNonNullElse(heuristics, Heuristics.DEFAULTS);
    }

    public record TermList(String id, MatchMode matchMode, RuleAction action, @Nullable String outcomeTarget,
                           List<String> terms) {
        public TermList {
            id = Objects.requireNonNullElse(id, "");
            matchMode = Objects.requireNonNullElse(matchMode, MatchMode.WHOLE_WORD);
            action = Objects.requireNonNullElse(action, RuleAction.NONE);
            terms = terms == null ? List.of() : List.copyOf(terms);
        }
    }

    public record RegexRule(String id, String pattern, RuleAction action, @Nullable String outcomeTarget) {
        public RegexRule {
            id = Objects.requireNonNullElse(id, "");
            pattern = Objects.requireNonNullElse(pattern, "");
            action = Objects.requireNonNullElse(action, RuleAction.NONE);
        }
    }

    public record Heuristic(RuleAction action, int threshold, int windowSeconds) {
        public Heuristic {
            action = Objects.requireNonNullElse(action, RuleAction.NONE);
        }

        static Heuristic off(int threshold, int windowSeconds) {
            return new Heuristic(RuleAction.NONE, threshold, windowSeconds);
        }
    }

    public record Heuristics(
        Heuristic messageRate,
        Heuristic repetition,
        Heuristic similarity,
        Heuristic caps,
        Heuristic links,
        Heuristic ipAddresses,
        Heuristic newAccounts,
        List<String> linkAllowlist
    ) {
        public static final Heuristics DEFAULTS = new Heuristics(Heuristic.off(6, 5), Heuristic.off(3, 60),
            Heuristic.off(3, 60), Heuristic.off(80, 0), Heuristic.off(0, 0), Heuristic.off(0, 0), Heuristic.off(24, 0), List.of());

        public Heuristics {
            messageRate = Objects.requireNonNullElse(messageRate, Heuristic.off(6, 5));
            repetition = Objects.requireNonNullElse(repetition, Heuristic.off(3, 60));
            similarity = Objects.requireNonNullElse(similarity, Heuristic.off(3, 60));
            caps = Objects.requireNonNullElse(caps, Heuristic.off(80, 0));
            links = Objects.requireNonNullElse(links, Heuristic.off(0, 0));
            ipAddresses = Objects.requireNonNullElse(ipAddresses, Heuristic.off(0, 0));
            newAccounts = Objects.requireNonNullElse(newAccounts, Heuristic.off(24, 0));
            linkAllowlist = linkAllowlist == null ? List.of() : List.copyOf(linkAllowlist);
        }
    }
}
