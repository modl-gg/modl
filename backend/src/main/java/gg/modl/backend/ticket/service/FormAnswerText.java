package gg.modl.backend.ticket.service;

import java.util.Collection;
import java.util.Objects;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

final class FormAnswerText {
    private static final String CHOICE_SEPARATOR = ", ";

    private FormAnswerText() {
    }

    static String of(@Nullable Object answer) {
        if (answer == null) {
            return "";
        }
        if (answer instanceof Collection<?> choices) {
            return choices.stream()
                .filter(Objects::nonNull)
                .map(FormAnswerText::of)
                .map(String::strip)
                .filter(choice -> !choice.isEmpty())
                .collect(Collectors.joining(CHOICE_SEPARATOR));
        }
        return answer.toString();
    }
}
