package gg.modl.backend.ticket.content;

import java.util.Collection;
import java.util.Objects;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

final class FormAnswerText {
    private static final String CHOICE_SEPARATOR = ", ";

    private FormAnswerText() {
    }

    static String of(@Nullable Object answer) {
        if (answer instanceof Collection<?> choices) {
            return choices.stream()
                .filter(Objects::nonNull)
                .map(Object::toString)
                .map(String::strip)
                .filter(choice -> !choice.isEmpty())
                .collect(Collectors.joining(CHOICE_SEPARATOR));
        }
        return asSubmitted(answer);
    }

    static String asSubmitted(@Nullable Object answer) {
        if (answer instanceof Collection<?> choices) {
            return choices.stream().map(String::valueOf).collect(Collectors.joining(CHOICE_SEPARATOR));
        }
        return Objects.toString(answer, "");
    }

    static boolean isPlain(@Nullable Object answer) {
        return answer == null || isSingle(answer)
            || (answer instanceof Collection<?> choices && choices.stream().allMatch(FormAnswerText::isSingle));
    }

    private static boolean isSingle(@Nullable Object value) {
        return value instanceof String || value instanceof Number || value instanceof Boolean;
    }
}
