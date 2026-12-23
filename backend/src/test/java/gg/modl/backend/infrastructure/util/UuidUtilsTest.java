package gg.modl.backend.infrastructure.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.infrastructure.exception.ValidationException;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UuidUtilsTest {
    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-uuid", "1-1-1-1-1", "11111111222233334444555555555555",
        "11111111-2222-3333-4444-5555555555556"})
    void aPlayerUuidThatIsNotCanonicalIsRefusedAsAnInvalidArgument(String value) {
        assertThatThrownBy(() -> UuidUtils.requireCanonical(value))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo("INVALID_ARGUMENT"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"11111111-2222-3333-4444-555555555555", "ABCDEF01-2222-3333-4444-555555555555"})
    void aCanonicalPlayerUuidIsParsed(String value) {
        assertThat(UuidUtils.requireCanonical(value)).isEqualTo(UUID.fromString(value));
    }
}
