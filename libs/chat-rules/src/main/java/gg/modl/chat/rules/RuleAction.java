package gg.modl.chat.rules;

public enum RuleAction {
    NONE,
    FLAG,
    WARN,
    BLOCK;

    public boolean isStrongerThan(RuleAction other) {
        return compareTo(other) > 0;
    }

    static RuleAction strongest(RuleAction first, RuleAction second) {
        return second.isStrongerThan(first) ? second : first;
    }
}
