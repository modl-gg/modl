package gg.modl.backend.ticket.form;

import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

final class AnswerCheck {
    static final String REQUIRED = "REQUIRED";
    static final String TOO_SHORT = "TOO_SHORT";
    static final String NOT_AN_OPTION = "NOT_AN_OPTION";
    static final String WRONG_KIND = "WRONG_KIND";

    private AnswerCheck() {
    }

    static Optional<FieldProblem> problemOf(FormField field, @Nullable Object answer, boolean hasFile, int shortestExplanation) {
        return switch (FieldType.drawnFor(field.getType())) {
            case TEXT -> textProblem(field, answer, 1);
            case TEXTAREA -> textProblem(field, answer, shortestExplanation);
            case DROPDOWN, MULTIPLE_CHOICE -> choiceProblem(field, answer);
            case CHECKBOX -> checkboxProblem(field, answer);
            case CHECKBOXES -> checkboxesProblem(field, answer);
            case FILE_UPLOAD -> fileProblem(field, answer, hasFile);
            case DESCRIPTION -> Optional.empty();
        };
    }

    private static Optional<FieldProblem> textProblem(FormField field, @Nullable Object answer, int shortest) {
        if (answer != null && !(answer instanceof String)) {
            return wrongKind(field);
        }
        int length = answer instanceof String text ? FieldAnswer.trimmed(text).length() : 0;
        if (!field.isRequired() || length >= shortest) {
            return Optional.empty();
        }
        return length == 0
            ? missing(field)
            : problem(field, "must be at least " + shortest + " characters", TOO_SHORT);
    }

    private static Optional<FieldProblem> choiceProblem(FormField field, @Nullable Object answer) {
        if (answer != null && !(answer instanceof String)) {
            return wrongKind(field);
        }
        return answer instanceof String choice ? optionProblem(field, List.of(choice)) : missingIfRequired(field);
    }

    private static Optional<FieldProblem> checkboxesProblem(FormField field, @Nullable Object answer) {
        List<String> choices = switch (answer) {
            case null -> List.of();
            case String joined -> FieldAnswer.choices(joined);
            case Collection<?> items when items.stream().allMatch(String.class::isInstance) ->
                items.stream().map(String.class::cast).toList();
            default -> null;
        };
        if (choices == null) {
            return wrongKind(field);
        }
        return choices.isEmpty() ? missingIfRequired(field) : optionProblem(field, choices);
    }

    private static Optional<FieldProblem> checkboxProblem(FormField field, @Nullable Object answer) {
        String state = answer instanceof Collection<?> ? null : FieldAnswer.text(answer);
        if (FieldAnswer.CHECKED.equals(state)) {
            return Optional.empty();
        }
        return answer == null || FieldAnswer.UNCHECKED.equals(state) ? missingIfRequired(field) : wrongKind(field);
    }

    private static Optional<FieldProblem> fileProblem(FormField field, @Nullable Object answer, boolean hasFile) {
        if (hasFile) {
            return Optional.empty();
        }
        return answer == null ? missingIfRequired(field) : wrongKind(field);
    }

    private static Optional<FieldProblem> optionProblem(FormField field, List<String> choices) {
        boolean offered = field.getOptions() != null && field.getOptions().containsAll(choices);
        return offered ? Optional.empty() : problem(field, "must be one of its options", NOT_AN_OPTION);
    }

    private static Optional<FieldProblem> missingIfRequired(FormField field) {
        return field.isRequired() ? missing(field) : Optional.empty();
    }

    private static Optional<FieldProblem> missing(FormField field) {
        return problem(field, "is required", REQUIRED);
    }

    private static Optional<FieldProblem> wrongKind(FormField field) {
        return problem(field, "has the wrong kind of answer", WRONG_KIND);
    }

    private static Optional<FieldProblem> problem(FormField field, String detail, String code) {
        String name = FieldAnswer.isBlank(field.getLabel()) ? field.getId() : field.getLabel();
        return Optional.of(new FieldProblem(field.getId(), name + " " + detail, code));
    }
}
