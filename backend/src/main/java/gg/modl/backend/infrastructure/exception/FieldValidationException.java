package gg.modl.backend.infrastructure.exception;

import java.util.List;

public class FieldValidationException extends ValidationException {
    private final transient List<FieldProblem> problems;

    public FieldValidationException(String message, String machineCode, List<FieldProblem> problems) {
        super(message, machineCode);
        this.problems = List.copyOf(problems);
    }

    public List<FieldProblem> problems() {
        return problems;
    }
}
