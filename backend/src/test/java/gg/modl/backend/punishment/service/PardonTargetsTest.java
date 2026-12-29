package gg.modl.backend.punishment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import org.junit.jupiter.api.Test;

class PardonTargetsTest {

    @Test
    void theTypeMismatchCodeIsTheOneThePluginBranchesOn() {
        assertThat(PardonTargets.TYPE_MISMATCH).isEqualTo("PUNISHMENT_TYPE_MISMATCH");
    }

    @Test
    void anUnknownPardonTypeIsAnInvalidArgumentNotATypeMismatch() {
        assertThatThrownBy(() -> PardonTargets.categoryOf("kick"))
            .isInstanceOfSatisfying(ValidationException.class,
                rejection -> assertThat(rejection.getMachineCode()).isEqualTo("INVALID_ARGUMENT"));
    }
}
