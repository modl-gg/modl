package gg.modl.chat.rules;

public final class RuleLimits {
    public static final int MAX_TERM_LISTS = 20;
    public static final int MAX_TERMS = 1000;
    public static final int MAX_ALLOW_TERMS = 1000;
    public static final int MAX_TERM_LENGTH = 64;
    public static final int MAX_REGEX_RULES = 50;
    public static final int MAX_UNFILTERED_REGEX_RULES = 3;
    public static final int MAX_PATTERN_LENGTH = 256;
    public static final int MAX_PROGRAM_SIZE = 256;
    public static final int MAX_TOTAL_PROGRAM_SIZE = 2048;
    public static final int MAX_ALLOWED_HOSTS = 200;
    public static final int MAX_HOST_LENGTH = 253;
    public static final int MAX_OUTCOME_TARGET_LENGTH = 64;
    public static final int MAX_INPUT_LENGTH = 512;
    public static final String RULE_ID_PATTERN = "^[A-Za-z0-9_-]{1,36}$";

    private RuleLimits() {
    }
}
