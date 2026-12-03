package gg.modl.backend.auth.signin;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmailChangeProofTest {
    @Test
    void theAuthenticatorWinsThenThePasswordThenACodeToTheCurrentAddress() {
        assertThat(EmailChangeProof.forFactors(true, true)).isEqualTo(EmailChangeProof.AUTHENTICATOR);
        assertThat(EmailChangeProof.forFactors(true, false)).isEqualTo(EmailChangeProof.AUTHENTICATOR);
        assertThat(EmailChangeProof.forFactors(false, true)).isEqualTo(EmailChangeProof.PASSWORD);
        assertThat(EmailChangeProof.forFactors(false, false)).isEqualTo(EmailChangeProof.CURRENT_ADDRESS_CODE);
    }
}
