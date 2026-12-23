package gg.modl.chat.rules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class InvalidRuleSetException extends Exception {
    private static final long serialVersionUID = 1L;

    private final transient List<RuleProblem> problems;

    InvalidRuleSetException(List<RuleProblem> problems) {
        super(describe(problems));
        this.problems = Collections.unmodifiableList(new ArrayList<>(problems));
    }

    public List<RuleProblem> problems() {
        return problems;
    }

    private static String describe(List<RuleProblem> problems) {
        StringBuilder text = new StringBuilder("The chat rules are invalid");
        for (RuleProblem problem : problems) {
            text.append("; ").append(problem);
        }
        return text.toString();
    }
}
