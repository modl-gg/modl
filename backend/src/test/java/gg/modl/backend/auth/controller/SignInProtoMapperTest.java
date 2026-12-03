package gg.modl.backend.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.auth.settings.SignInMethod;
import gg.modl.backend.auth.signin.AccountSecurity;
import gg.modl.backend.auth.signin.EmailChangeProof;
import gg.modl.backend.auth.signin.SecondFactorState;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SignInProtoMapperTest {
    @Test
    void everyEmailChangeProofMapsToItsOwnWireValue() {
        Map<EmailChangeProof, gg.modl.proto.modl.v1.EmailChangeProof> expected = new EnumMap<>(EmailChangeProof.class);
        expected.put(EmailChangeProof.AUTHENTICATOR, gg.modl.proto.modl.v1.EmailChangeProof.EMAIL_CHANGE_PROOF_AUTHENTICATOR);
        expected.put(EmailChangeProof.PASSWORD, gg.modl.proto.modl.v1.EmailChangeProof.EMAIL_CHANGE_PROOF_PASSWORD);
        expected.put(EmailChangeProof.CURRENT_ADDRESS_CODE,
            gg.modl.proto.modl.v1.EmailChangeProof.EMAIL_CHANGE_PROOF_CURRENT_ADDRESS_CODE);

        assertThat(expected).containsOnlyKeys(EmailChangeProof.values());
        expected.forEach((proof, wire) ->
            assertThat(SignInProtoMapper.toProto(security(proof)).getEmailChangeProof()).isEqualTo(wire));
    }

    private static AccountSecurity security(EmailChangeProof proof) {
        return new AccountSecurity(SignInMethod.EMAIL_CODE, false, false, null, 0, 0, false, true,
            SecondFactorState.SATISFIED, proof);
    }
}
