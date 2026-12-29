package gg.modl.backend.auth;

import gg.modl.backend.auth.data.AuthCode;
import gg.modl.backend.auth.data.AuthCodePurpose;
import gg.modl.backend.auth.repository.AuthCodeRepository;
import gg.modl.backend.auth.signin.CredentialAttempts;
import gg.modl.backend.auth.signin.SignInClient;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.email.EmailHTMLTemplate;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.email.ValidityPeriod;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.onetimecode.OneTimeCodeCodec;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Duration;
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
        sendCode(server, email, AuthCodePurpose.SIGN_IN, EmailHTMLTemplate.USER_CODE, "Login code");
    }

    public void sendEmailChangeCode(Server server, String newEmail) {
        requireSent(sendCode(server, newEmail, AuthCodePurpose.EMAIL_CHANGE, EmailHTMLTemplate.EMAIL_CHANGE_CODE, "Email change code"));
    }

    public void sendEmailChangeApprovalCode(Server server, String currentEmail) {
        requireSent(sendCode(server, currentEmail, AuthCodePurpose.EMAIL_CHANGE_APPROVAL, EmailHTMLTemplate.EMAIL_CHANGE_APPROVAL_CODE,
            "Email change approval code"));
    }

    public void sendSignInMethodConfirmationCode(Server server, String email) {
        requireSent(sendCode(server, email, AuthCodePurpose.SIGN_IN_METHOD_CONFIRMATION,
            EmailHTMLTemplate.SIGN_IN_METHOD_CONFIRMATION_CODE, "Sign-in method confirmation code"));
    }

    private static void requireSent(CodeIssue issue) {
        issue.refusedFor().ifPresent(wait -> {
            throw AuthFailures.tooManyAttempts(wait);
        });
    }

    private CodeIssue sendCode(Server server, String email, AuthCodePurpose purpose, EmailHTMLTemplate.CodeTemplate template,
                               String consoleLabel) {
        String recipient = EmailAddressUtil.normalize(email);
        if (recipient == null) {
            throw new ValidationException("A valid email address is required");
        }
        ValidityPeriod validity = codeValidity();
        CodeIssue issue = issueCode(recipient, purpose);
        issue.code().ifPresent(code -> emailService.send(
            recipient,
            template.build(server.getServerName(), code, validity),
            "%s for %s: %s (valid %s)".formatted(consoleLabel, recipient, code, validity.describe())));
        return issue;
    }

    public boolean verifySignInCode(Server server, String email, String code, SignInClient client) {
        return credentialAttempts.reserveEmailCode(email, client.network()).passes(
            () -> verifyCode(server, email, AuthCodePurpose.SIGN_IN, code));
    }

    public boolean verifyCode(Server server, String email, AuthCodePurpose purpose, String code) {
        return checkCode(email, purpose, code, authCodeRepository::consumeIfHashMatches);
    }

    public boolean matchesCode(String email, AuthCodePurpose purpose, String code) {
        return checkCode(email, purpose, code, authCodeRepository::findIfHashMatches);
    }

    private boolean checkCode(String email, AuthCodePurpose purpose, String code, CodeLookup lookup) {
        String normalizedEmail = EmailAddressUtil.normalize(email);
        if (normalizedEmail == null) {
            return false;
        }
        Instant now = clock.instant();
        LoginCodeLimits limits = limits();

        String codeHash = oneTimeCodeCodec.hash(code);
        if (unitOfWork.write(() -> matchOrCountFailure(normalizedEmail, purpose, codeHash, now, limits, lookup))) {
            return true;
        }
        announceIfLockedOut(normalizedEmail, purpose, now, limits);
        return false;
    }

    private boolean matchOrCountFailure(String normalizedEmail, AuthCodePurpose purpose, String codeHash, Instant now,
                                        LoginCodeLimits limits, CodeLookup lookup) {
        authCodeRepository.lock(normalizedEmail, purpose);
        Optional<AuthCode> matched = lookup.find(normalizedEmail, purpose, codeHash, now,
            limits.failureWindowThreshold(now), limits.failureLimit());
        if (matched.isPresent()) {
            return true;
        }
        authCodeRepository.recordFailedAttempt(normalizedEmail, purpose, now,
            limits.failureWindowThreshold(now), limits.failureWindowEnd(now));
        return false;
    }

    private CodeIssue issueCode(String normalizedEmail, AuthCodePurpose purpose) {
        Instant now = clock.instant();
        LoginCodeLimits limits = limits();
        Optional<Instant> lockedUntil = announceIfLockedOut(normalizedEmail, purpose, now, limits);
        if (lockedUntil.isPresent()) {
            return CodeIssue.refused(Duration.between(now, lockedUntil.get()));
        }

        String code = oneTimeCodeCodec.generateNumericCode(EMAIL_CODE_LENGTH);
        boolean issued = authCodeRepository.issue(normalizedEmail, purpose, oneTimeCodeCodec.hash(code), now,
            limits.codeExpiry(now), limits.cooldownThreshold(now));
        if (issued) {
            return CodeIssue.issued(code);
        }
        log.debug("Skipped issuing a code for {}; the previous code is still in its cooldown", EmailAddressUtil.mask(normalizedEmail));
        return duringCooldown(authCodeRepository.find(normalizedEmail, purpose), now, limits);
    }

    private static CodeIssue duringCooldown(Optional<AuthCode> earlier, Instant now, LoginCodeLimits limits) {
        if (earlier.isEmpty()) {
            return CodeIssue.refused(limits.issueCooldown());
        }
        AuthCode code = earlier.get();
        return limits.stillUsable(code, now) ? CodeIssue.earlierCodeStands() : CodeIssue.refused(limits.cooldownLeft(code, now));
    }

    private Optional<Instant> announceIfLockedOut(String normalizedEmail, AuthCodePurpose purpose, Instant now, LoginCodeLimits limits) {
        Optional<Instant> lockedUntil = authCodeRepository.find(normalizedEmail, purpose)
            .flatMap(stored -> limits.lockedUntil(stored, now));
        lockedUntil.ifPresent(until -> loginLockoutNotice.announce(normalizedEmail, until, now));
        return lockedUntil;
    }

    private LoginCodeLimits limits() {
        return LoginCodeLimits.from(authConfiguration);
    }

    private ValidityPeriod codeValidity() {
        return new ValidityPeriod(limits().codeLifetime());
    }

    private interface CodeLookup {
        Optional<AuthCode> find(String email, AuthCodePurpose purpose, String codeHash, Instant now, Instant failureWindowStartedAfter,
                                int maxRecentFailures);
    }

    private record CodeIssue(Optional<String> code, Optional<Duration> refusedFor) {
        static CodeIssue issued(String code) {
            return new CodeIssue(Optional.of(code), Optional.empty());
        }

        static CodeIssue earlierCodeStands() {
            return new CodeIssue(Optional.empty(), Optional.empty());
        }

        static CodeIssue refused(Duration wait) {
            return new CodeIssue(Optional.empty(), Optional.of(wait));
        }

        @Override
        public String toString() {
            return "CodeIssue[refusedFor=" + refusedFor + "]";
        }
    }
}
