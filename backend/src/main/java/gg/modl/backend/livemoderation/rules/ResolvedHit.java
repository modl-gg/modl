package gg.modl.backend.livemoderation.rules;

import gg.modl.chat.rules.RuleAction;
import gg.modl.chat.rules.RuleKind;
import org.jspecify.annotations.Nullable;

public record ResolvedHit(RuleKind kind, String ruleId, RuleAction action, @Nullable String outcomeTarget) {
    public int severity() {
        return switch (action) {
            case NONE -> 0;
            case FLAG -> 1;
            case WARN -> 2;
            case BLOCK -> 3;
        };
    }
}
