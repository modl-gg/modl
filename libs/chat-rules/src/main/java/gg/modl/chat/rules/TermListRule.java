package gg.modl.chat.rules;

import org.jspecify.annotations.Nullable;

import java.util.List;

final class TermListRule {
    private final String id;
    private final MatchMode mode;
    private final RuleAction action;
    private final @Nullable String outcomeTarget;
    private final List<TermPattern> terms;

    TermListRule(String id, MatchMode mode, RuleAction action, @Nullable String outcomeTarget, List<TermPattern> terms) {
        this.id = id;
        this.mode = mode;
        this.action = action;
        this.outcomeTarget = outcomeTarget;
        this.terms = terms;
    }

    String id() {
        return id;
    }

    MatchMode mode() {
        return mode;
    }

    RuleAction action() {
        return action;
    }

    @Nullable String outcomeTarget() {
        return outcomeTarget;
    }

    List<TermPattern> terms() {
        return terms;
    }

    RuleHit hit() {
        return new RuleHit(RuleKind.TERM, id, action, outcomeTarget);
    }
}
