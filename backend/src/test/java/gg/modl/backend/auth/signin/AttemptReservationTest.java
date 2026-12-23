package gg.modl.backend.auth.signin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.auth.AuthFailures;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AttemptReservationTest {
    private static final String EMAIL = "mod@example.com";
    private static final int SHORT_WINDOW = 5;

    private final CredentialAttempts attempts = new CredentialAttempts(new BucketPool());

    @Test
    void aCheckThatFailsAtRuntimeGivesItsTokenBackAndRethrows() {
        IllegalStateException outage = new IllegalStateException("database moving");
        for (int attempt = 0; attempt < SHORT_WINDOW * 2; attempt++) {
            assertThatThrownBy(() -> attempts.reserveSecondFactor(EMAIL).requirePass(() -> {
                throw outage;
            }, AuthFailures::secondFactorInvalid)).isSameAs(outage);
        }

        assertThatCode(() -> attempts.reserveSecondFactor(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void aMismatchKeepsItsTokenAndThrowsTheSuppliedRefusal() {
        for (int attempt = 0; attempt < SHORT_WINDOW; attempt++) {
            assertThatThrownBy(() -> attempts.reserveSecondFactor(EMAIL).requirePass(() -> false, AuthFailures::secondFactorInvalid))
                .isInstanceOf(ValidationException.class);
        }

        assertThatThrownBy(() -> attempts.reserveSecondFactor(EMAIL)).isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void aMatchSettlesTheReservationAndReturnsTheCheckedValue() {
        for (int attempt = 0; attempt < SHORT_WINDOW - 1; attempt++) {
            attempts.reserveSecondFactor(EMAIL).passes(() -> false);
        }

        assertThat(attempts.reserveSecondFactor(EMAIL).require(() -> Optional.of("session"), AuthFailures::secondFactorInvalid))
            .isEqualTo("session");
        for (int attempt = 0; attempt < SHORT_WINDOW; attempt++) {
            attempts.reserveSecondFactor(EMAIL);
        }
    }
}
