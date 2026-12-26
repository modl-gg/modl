package gg.modl.backend.infrastructure.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import gg.modl.backend.infrastructure.exception.FieldProblem;
import gg.modl.backend.infrastructure.exception.FieldValidationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;

class BeanValidationRunnerTest {
    @Test
    void everyInvalidFieldIsNamedInAStableOrder() {
        try (ValidatorFactory validators = Validation.buildDefaultValidatorFactory()) {
            BeanValidationRunner runner = new BeanValidationRunner(validators.getValidator());

            assertThatExceptionOfType(FieldValidationException.class)
                .isThrownBy(() -> runner.validate(new Example("too long", 11)))
                .satisfies(refused -> {
                    assertThat(refused.getMachineCode()).isEqualTo("INVALID_ARGUMENT");
                    assertThat(refused.userMessage()).isEqualTo("at most 10");
                    assertThat(refused.problems()).containsExactly(
                        new FieldProblem("count", "at most 10", "Max"), new FieldProblem("name", "at most 3 characters", "Size"));
                });
            assertThatCode(() -> runner.validate(new Example("ok", 10))).doesNotThrowAnyException();
        }
    }

    private record Example(@Size(max = 3, message = "at most 3 characters") String name,
                           @Max(value = 10, message = "at most 10") int count) {
    }
}
