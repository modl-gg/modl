package gg.modl.chat.rules;

public enum RuleKind {
    TERM("term"),
    REGEX("regex"),
    HEURISTIC("heuristic");

    private final String prefix;

    RuleKind(String prefix) {
        this.prefix = prefix;
    }

    public String prefix() {
        return prefix;
    }
}
