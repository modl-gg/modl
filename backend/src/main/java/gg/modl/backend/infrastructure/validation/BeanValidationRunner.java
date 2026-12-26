package gg.modl.backend.infrastructure.validation;

import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.infrastructure.exception.FieldValidationException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class BeanValidationRunner {
    private static final String INVALID_ARGUMENT = "INVALID_ARGUMENT";
    private static final Comparator<FieldProblem> BY_PATH =
        Comparator.comparing(FieldProblem::field).thenComparing(FieldProblem::message);

    private final Validator validator;

    public <T> void validate(T target) {
        List<FieldProblem> problems = validator.validate(target).stream()
            .map(BeanValidationRunner::problemOf)
            .sorted(BY_PATH)
            .toList();
        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems.getFirst().message(), INVALID_ARGUMENT, problems);
        }
    }

    private static FieldProblem problemOf(ConstraintViolation<?> violation) {
        return new FieldProblem(violation.getPropertyPath().toString(), violation.getMessage(),
            violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName());
    }
}
