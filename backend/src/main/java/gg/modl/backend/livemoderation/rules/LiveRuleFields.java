package gg.modl.backend.livemoderation.rules;

import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.chat.rules.Heuristic;
import gg.modl.chat.rules.RuleProblem;
import org.jspecify.annotations.Nullable;

final class LiveRuleFields {
    private LiveRuleFields() {
    }

    static FieldProblem problemOf(RuleProblem problem) {
        return new FieldProblem(pathOf(problem), problem.detail(), problem.reason().name());
    }

    private static String pathOf(RuleProblem problem) {
        return switch (problem.field()) {
            case TERM_LIST -> "rules.term_lists" + element(problem.index());
            case TERM -> termPath(problem);
            case ALLOW_TERM -> "rules.allow_terms" + element(problem.index());
            case REGEX_RULE -> "rules.regex_rules" + element(problem.index());
            case HEURISTIC -> heuristicPath(problem.heuristic());
            case ALLOWED_HOST -> "rules.heuristics.link_allowlist" + element(problem.index());
        };
    }

    private static String heuristicPath(@Nullable Heuristic heuristic) {
        return heuristic == null ? "rules.heuristics" : "rules.heuristics." + heuristic.id();
    }

    private static String termPath(RuleProblem problem) {
        return problem.index() == RuleProblem.NO_INDEX
            ? "rules.term_lists"
            : "rules.term_lists" + element(problem.index()) + ".terms" + element(problem.itemIndex());
    }

    private static String element(int index) {
        return index == RuleProblem.NO_INDEX ? "" : "[" + index + "]";
    }
}
