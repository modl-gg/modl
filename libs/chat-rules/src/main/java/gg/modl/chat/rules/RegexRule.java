package gg.modl.chat.rules;

import com.google.re2j.Pattern;
import org.jspecify.annotations.Nullable;

import java.util.List;

final class RegexRule {
    static final int FLAGS = Pattern.CASE_INSENSITIVE;

    private final String id;
    private final Pattern pattern;
    private final RuleAction action;
    private final @Nullable String outcomeTarget;
    private final List<String> atoms;

    RegexRule(String id, Pattern pattern, RuleAction action, @Nullable String outcomeTarget, List<String> atoms) {
        this.id = id;
        this.pattern = pattern;
        this.action = action;
        this.outcomeTarget = outcomeTarget;
        this.atoms = atoms;
    }

    static Pattern compile(String source) {
        return Pattern.compile(source, FLAGS);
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

    List<String> atoms() {
        return atoms;
    }

    boolean matches(String folded) {
        return pattern.matcher(folded).find();
    }

    RuleHit hit() {
        return new RuleHit(RuleKind.REGEX, id, action, outcomeTarget);
    }
}
