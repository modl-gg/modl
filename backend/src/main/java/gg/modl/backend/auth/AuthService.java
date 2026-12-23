package gg.modl.backend.auth;

import gg.modl.backend.auth.data.AuthCode;
import gg.modl.backend.auth.repository.AuthCodeRepository;
import gg.modl.backend.auth.signin.AttemptReservation;
import gg.modl.backend.auth.signin.CredentialAttempts;
import gg.modl.backend.auth.signin.SignInClient;
import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.email.EmailHTMLTemplate;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.email.ValidityPeriod;
import gg.modl.backend.infrastructure.onetimecode.OneTimeCodeCodec;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {
    static final int EMAIL_CODE_LENGTH = 6;

    private final EmailService emailService;
    private final AuthCodeRepository authCodeRepository;
    private final AuthConfiguration authConfiguration;
    private final OneTimeCodeCodec oneTimeCodeCodec;
    private final LoginLockoutNotice loginLockoutNotice;
    private final CredentialAttempts credentialAttempts;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public void sendUserLoginCode(Server server, String email) {
        sendCodeMessage(server, email, EmailHTMLTemplate.USER_CODE, "Login code");
    }

    public void sendEmailChangeCode(Server server, String newEmail) {
        sendCodeMessage(server, newEmail, EmailHTMLTemplate.EMAIL_CHANGE_CODE, "Email change code");
    }

    public void sendEmailChangeApprovalCode(Server server, String currentEmail) {
        sendCodeMessage(server, currentEmail, EmailHTMLTemplate.EMAIL_CHANGE_APPROVAL_CODE, "Email change approval code");
    }

    public void sendSignInMethodConfirmationCode(Server server, String email) {
        sendCodeMessage(server, email, EmailHTMLTemplate.SIGN_IN_METHOD_CONFIRMATION_CODE, "Sign-in method confirmation code");
    }

    private void sendCodeMessage(Server server, String email, EmailHTMLTemplate.CodeTemplate template, String consoleLabel) {
        String recipient = EmailAddressUtil.requireNormalized(email);
        ValidityPeriod validity = codeValidity();
        issueCode(recipient).ifPresent(code -> emailService.send(
            recipient,
            template.build(server.getServerName(), code, validity),
            "%s for %s: %s (valid %s)".formatted(consoleLabel, recipient, code, validity.describe())));
    }

    public boolean verifySignInCode(Server server, String email, String code, SignInClient client) {
        AttemptReservation reservation = credentialAttempts.reserveEmailCode(email, client.network());
        boolean verified;
        try {
            verified = verifyCode(server, email, code);
        } catch (RuntimeException failure) {
            reservation.refund();
            throw failure;
        }
        if (verified) {
            reservation.succeeded();
        }
        return verified;
    }

    public boolean verifyCode(Server server, String email, String code) {
        return checkCode(email, code, authCodeRepository::consumeIfHashMatches);
    }

    public boolean matchesCode(String email, String code) {
        return checkCode(email, code, authCodeRepository::findIfHashMatches);
    }

    private boolean checkCode(String email, String code, CodeLookup lookup) {
        String normalizedEmail = EmailAddressUtil.normalize(email);
        if (normalizedEmail == null) {
            return false;
        }
        Instant now = clock.instant();
        LoginCodeLimits limits = limits();

        String codeHash = oneTimeCodeCodec.hash(code);
        if (unitOfWork.write(() -> matchOrCountFailure(normalizedEmail, codeHash, now, limits, lookup))) {
            return true;
        }
        announceIfLockedOut(normalizedEmail, now, limits);
        return false;
    }

    private boolean matchOrCountFailure(String normalizedEmail, String codeHash, Instant now, LoginCodeLimits limits,
                                        CodeLookup lookup) {
        authCodeRepository.lock(normalizedEmail);
        Optional<AuthCode> matched = lookup.find(normalizedEmail, codeHash, now, limits.failureWindowThreshold(now),
            limits.failureLimit());
        if (matched.isPresent()) {
            return true;
        }
        authCodeRepository.recordFailedAttempt(normalizedEmail, now,
            limits.failureWindowThreshold(now), limits.failureWindowEnd(now));
        return false;
    }

    private Optional<String> issueCode(String normalizedEmail) {
        Instant now = clock.instant();
        LoginCodeLimits limits = limits();
        if (announceIfLockedOut(normalizedEmail, now, limits)) {
            return Optional.empty();
        }

        String code = oneTimeCodeCodec.generateNumericCode(EMAIL_CODE_LENGTH);
        boolean issued = authCodeRepository.issue(normalizedEmail, oneTimeCodeCodec.hash(code), now,
            limits.codeExpiry(now), limits.cooldownThreshold(now));
        if (!issued) {
            log.debug("Skipped issuing a code for {}; the previous code is still in its cooldown", EmailAddressUtil.mask(normalizedEmail));
            return Optional.empty();
        }
        return Optional.of(code);
    }

    private boolean announceIfLockedOut(String normalizedEmail, Instant now, LoginCodeLimits limits) {
        Optional<Instant> lockedUntil = authCodeRepository.find(normalizedEmail)
            .flatMap(stored -> limits.lockedUntil(stored, now));
        lockedUntil.ifPresent(until -> loginLockoutNotice.announce(normalizedEmail, until, now));
        return lockedUntil.isPresent();
    }

    private LoginCodeLimits limits() {
        return LoginCodeLimits.from(authConfiguration);
    }

    private ValidityPeriod codeValidity() {
        return new ValidityPeriod(limits().codeLifetime());
    }

    private interface CodeLookup {
        Optional<AuthCode> find(String email, String codeHash, Instant now, Instant failureWindowStartedAfter, int maxRecentFailures);
    }
}
