package gg.modl.chat.rules;

final class HeuristicRule {
    private final Heuristic heuristic;
    private final RuleAction action;
    private final int threshold;
    private final int windowSeconds;

    HeuristicRule(Heuristic heuristic, RuleAction action, int threshold, int windowSeconds) {
        this.heuristic = heuristic;
        this.action = action;
        this.threshold = threshold;
        this.windowSeconds = windowSeconds;
    }

    Heuristic heuristic() {
        return heuristic;
    }

    RuleAction action() {
        return action;
    }

    int threshold() {
        return threshold;
    }

    int windowSeconds() {
        return windowSeconds;
    }

    RuleHit hit() {
        return new RuleHit(RuleKind.HEURISTIC, heuristic.id(), action, null);
    }
}
