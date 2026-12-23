package gg.modl.chat.rules;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

public final class RuleHit {
    private static final char ID_SEPARATOR = ':';

    private final RuleKind kind;
    private final String ruleId;
    private final RuleAction action;
    private final @Nullable String outcomeTarget;

    RuleHit(RuleKind kind, String ruleId, RuleAction action, @Nullable String outcomeTarget) {
        this.kind = kind;
        this.ruleId = ruleId;
        this.action = action;
        this.outcomeTarget = outcomeTarget;
    }

    public RuleKind kind() {
        return kind;
    }

    public String ruleId() {
        return ruleId;
    }

    public RuleAction action() {
        return action;
    }

    public @Nullable String outcomeTarget() {
        return outcomeTarget;
    }

    public String loggedId() {
        return kind.prefix() + ID_SEPARATOR + ruleId;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RuleHit)) {
            return false;
        }
        RuleHit hit = (RuleHit) other;
        return kind == hit.kind && ruleId.equals(hit.ruleId) && action == hit.action && Objects.equals(outcomeTarget, hit.outcomeTarget);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, ruleId, action, outcomeTarget);
    }

    @Override
    public String toString() {
        return loggedId() + "=" + action;
    }
}
