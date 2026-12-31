package gg.modl.backend.infrastructure.exception;

import java.util.List;

public class FieldValidationException extends ValidationException {
    private static final String INVALID_ARGUMENT = "INVALID_ARGUMENT";

    private final transient List<FieldProblem> problems;

    public FieldValidationException(List<FieldProblem> problems) {
        this(problems.getFirst().message(), INVALID_ARGUMENT, problems);
    }

    public FieldValidationException(String message, String machineCode, List<FieldProblem> problems) {
        super(message, machineCode);
        this.problems = List.copyOf(problems);
    }

    public List<FieldProblem> problems() {
        return problems;
    }
}
