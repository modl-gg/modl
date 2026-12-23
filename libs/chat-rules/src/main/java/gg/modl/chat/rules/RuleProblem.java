package gg.modl.chat.rules;

import gg.modl.chat.text.CharacterClasses;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public final class RuleProblem {
    public enum Field {
        TERM_LIST,
        TERM,
        ALLOW_TERM,
        REGEX_RULE,
        HEURISTIC,
        ALLOWED_HOST
    }

    public enum Reason {
        INVALID_ID,
        DUPLICATE_ID,
        MISSING_ACTION,
        MISSING_MATCH_MODE,
        TOO_MANY,
        TOO_LONG,
        EMPTY_AFTER_NORMALIZATION,
        INVALID_PATTERN,
        PROGRAM_TOO_LARGE,
        NEEDS_LITERAL,
        UNMATCHABLE_LITERAL,
        THRESHOLD_OUT_OF_RANGE,
        WINDOW_OUT_OF_RANGE,
        INVALID_HOST
    }

    public static final int NO_INDEX = -1;
    public static final int NO_CODE_POINT = -1;

    private final Field field;
    private final int index;
    private final int itemIndex;
    private final @Nullable Heuristic heuristic;
    private final int codePoint;
    private final Reason reason;
    private final String detail;

    RuleProblem(Field field, int index, int itemIndex, @Nullable Heuristic heuristic, int codePoint, Reason reason, String detail) {
        this.field = field;
        this.index = index;
        this.itemIndex = itemIndex;
        this.heuristic = heuristic;
        this.codePoint = codePoint;
        this.reason = reason;
        this.detail = detail;
    }

    public Field field() {
        return field;
    }

    public int index() {
        return index;
    }

    public int itemIndex() {
        return itemIndex;
    }

    public @Nullable Heuristic heuristic() {
        return heuristic;
    }

    public int codePoint() {
        return codePoint;
    }

    public Reason reason() {
        return reason;
    }

    public String detail() {
        return detail;
    }

    static String describe(int codePoint) {
        String code = String.format(Locale.ROOT, "U+%04X", codePoint);
        return CharacterClasses.isWordCharacter(codePoint) ? code + " (" + new String(Character.toChars(codePoint)) + ")" : code;
    }

    @Override
    public String toString() {
        StringBuilder text = new StringBuilder(field.name());
        if (heuristic != null) {
            text.append(' ').append(heuristic.id());
        }
        if (index != NO_INDEX) {
            text.append(' ').append(index);
        }
        if (itemIndex != NO_INDEX) {
            text.append('.').append(itemIndex);
        }
        return text.append(": ").append(detail).toString();
    }
}
