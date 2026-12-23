package gg.modl.chat.rules;

import com.google.re2j.Pattern;
import org.jspecify.annotations.Nullable;

final class RegexRule {
    private final String id;
    private final Pattern pattern;
    private final RuleAction action;
    private final @Nullable String outcomeTarget;

    RegexRule(String id, Pattern pattern, RuleAction action, @Nullable String outcomeTarget) {
        this.id = id;
        this.pattern = pattern;
        this.action = action;
        this.outcomeTarget = outcomeTarget;
    }

    String id() {
        return id;
    }

    String pattern() {
        return pattern.pattern();
    }

    RuleAction action() {
        return action;
    }

    @Nullable String outcomeTarget() {
        return outcomeTarget;
    }

    boolean matches(String folded) {
        return pattern.matcher(folded).find();
    }

    RuleHit hit() {
        return new RuleHit(RuleKind.REGEX, id, action, outcomeTarget);
    }
}
