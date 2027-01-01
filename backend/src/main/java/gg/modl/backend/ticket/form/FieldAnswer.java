package gg.modl.backend.ticket.form;

import gg.modl.backend.database.text.VisibleText;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

final class FieldAnswer {
    static final String CHECKED = "true";
    static final String UNCHECKED = "false";
    private static final String CHOICE_SEPARATOR = ",";
    private static final char BYTE_ORDER_MARK = '\uFEFF';

    private FieldAnswer() {
    }

    static boolean isGiven(@Nullable Object answer) {
        return switch (answer) {
            case null -> false;
            case String text -> !isBlank(text);
            case Collection<?> choices -> !choices.isEmpty();
            default -> true;
        };
    }

    static @Nullable String text(@Nullable Object answer) {
        return switch (answer) {
            case String text -> text;
            case Boolean checked -> checked ? CHECKED : UNCHECKED;
            case Collection<?> choices -> choices.stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(choice -> !choice.isEmpty())
                .collect(Collectors.joining(CHOICE_SEPARATOR));
            case null, default -> null;
        };
    }

    static List<String> choices(String joined) {
        return Arrays.stream(joined.split(CHOICE_SEPARATOR)).map(FieldAnswer::trimmed).filter(choice -> !choice.isEmpty()).toList();
    }

    static String trimmed(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isBrowserSpace(text.charAt(start))) {
            start++;
        }
        while (end > start && isBrowserSpace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    static boolean isBlank(@Nullable String text) {
        return !VisibleText.isIn(text);
    }

    private static boolean isBrowserSpace(char character) {
        return Character.isSpaceChar(character) || (character >= '\t' && character <= '\r') || character == BYTE_ORDER_MARK;
    }
}
