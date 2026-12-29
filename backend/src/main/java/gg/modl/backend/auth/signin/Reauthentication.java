package gg.modl.backend.auth.signin;

import gg.modl.backend.auth.AuthFailures;
import gg.modl.backend.auth.AuthService;
import gg.modl.backend.auth.data.AuthCodePurpose;
import gg.modl.backend.auth.password.PasswordPolicy;
import gg.modl.backend.auth.password.PasswordVerification;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.totp.SecondFactorVerifier;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class Reauthentication {
    static final Duration FRESH_SESSION = Duration.ofMinutes(15);

    private final PasswordVerification passwordVerification;
    private final AccountFactors accountFactors;
    private final SecondFactorVerifier secondFactorVerifier;
    private final CredentialAttempts credentialAttempts;
    private final AuthService authService;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public void require(Server server, AuthSessionData session, SensitiveOperation operation, CredentialProof proof,
                        SignInClient client) {
        String email = session.getEmail();
        switch (operation) {
            case CHANGE_PASSWORD -> {
                if (!isFresh(session) || session.getAuthMethod() == AuthMethod.PASSWORD) {
                    requirePassword(email, proof, client);
                }
            }
            case MANAGE_TOTP -> {
                if (!isFresh(session) || session.getAuthMethod() != AuthMethod.PASSKEY) {
                    requireCode(email, proof);
                }
            }
            case ADD_CREDENTIAL, REMOVE_CREDENTIAL -> {
                if (!isFresh(session)) {
                    requireAccountProof(server, email, AuthCodePurpose.SIGN_IN_METHOD_CONFIRMATION, proof, client);
                }
            }
        }
    }

    public EmailChangeProof emailChangeProof(String email) {
        return EmailChangeProof.forFactors(accountFactors.totpEnabled(email), accountFactors.hasPassword(email));
    }

    public void sendCurrentAddressCode(Server server, AuthSessionData session) {
        String email = session.getEmail();
        if (emailChangeProof(email) == EmailChangeProof.CURRENT_ADDRESS_CODE) {
            authService.sendSignInMethodConfirmationCode(server, email);
        }
    }

    public void requireForEmailChange(Server server, AuthSessionData session, CredentialProof proof, SignInClient client) {
        requireAccountProof(server, session.getEmail(), AuthCodePurpose.EMAIL_CHANGE_APPROVAL, proof, client);
    }

    private void requireAccountProof(Server server, String email, AuthCodePurpose codePurpose, CredentialProof proof, SignInClient client) {
        switch (emailChangeProof(email)) {
            case AUTHENTICATOR -> requireCode(email, proof);
            case PASSWORD -> requirePassword(email, proof, client);
            case CURRENT_ADDRESS_CODE -> requireCurrentAddressCode(server, email, codePurpose, proof);
        }
    }

    private void requireCurrentAddressCode(Server server, String email, AuthCodePurpose purpose, CredentialProof proof) {
        String code = proof.secondFactorCode().orElseThrow(AuthFailures::reauthenticationRequired);
        credentialAttempts.reserveSecondFactor(email)
            .requirePass(() -> authService.verifyCode(server, email, purpose, code), AuthFailures::secondFactorInvalid);
    }

    boolean isFresh(AuthSessionData session) {
        return session.getAuthMethod().provesTheAccount()
            && !session.getCreatedAt().plus(FRESH_SESSION).isBefore(clock.instant());
    }

    private void requirePassword(String email, CredentialProof proof, SignInClient client) {
        String presented = proof.password().orElseThrow(AuthFailures::reauthenticationRequired);
        passwordVerification.verify(email, PasswordPolicy.normalize(presented), client, () -> true,
            AuthFailures::currentPasswordInvalid);
    }

    private void requireCode(String email, CredentialProof proof) {
        String code = proof.secondFactorCode().orElseThrow(AuthFailures::reauthenticationRequired);
        credentialAttempts.reserveSecondFactor(email).requirePass(
            () -> unitOfWork.write(() -> secondFactorVerifier.verify(email, code).isPresent()), AuthFailures::secondFactorInvalid);
    }
}
