package gg.modl.backend.auth;

import static gg.modl.backend.auth.data.AuthCodePurpose.SIGN_IN;
import static gg.modl.backend.database.jooq.Tables.AUTH_CODES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import gg.modl.backend.auth.data.AuthCodePurpose;
import gg.modl.backend.auth.repository.AuthRepositories;
import gg.modl.backend.auth.signin.CredentialAttempts;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.onetimecode.OneTimeCodeCodec;
import gg.modl.backend.infrastructure.onetimecode.OneTimeCodeConditions;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import gg.modl.backend.support.sql.SqlTestDatabase;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Locale;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class AuthServiceContractTest {
    private static final String EMAIL = "mod@example.com";

    private final Server server = TestServers.server("Server", "owner@example.com");
    private final AuthConfiguration configuration = new AuthConfiguration();
    private final EmailService emailService = mock(EmailService.class);
    private final OperatorNotice operatorNotice = mock(OperatorNotice.class);

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void theEmailedCodeSignsInOnce(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            AuthService service = service(database);

            service.sendUserLoginCode(server, "Mod@Example.com");

            String code = sentCode(EMAIL);
            assertThat(service.verifyCode(server, EMAIL, SIGN_IN, code)).isTrue();
            assertThat(service.verifyCode(server, EMAIL, SIGN_IN, code)).isFalse();
        }
    }

    @SqlContractTest
    void matchingACodeLeavesItUsableAndAWrongMatchCountsAsAFailure(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            AuthService service = service(database);

            service.sendUserLoginCode(server, EMAIL);

            String code = sentCode(EMAIL);
            assertThat(service.matchesCode(EMAIL, SIGN_IN, "not-the-code")).isFalse();
            assertThat(service.matchesCode(EMAIL, SIGN_IN, code)).isTrue();
            assertThat(service.matchesCode(EMAIL, SIGN_IN, code)).isTrue();
            assertThat(database.dsl().select(AUTH_CODES.FAILED_ATTEMPTS).from(AUTH_CODES).fetchOne(AUTH_CODES.FAILED_ATTEMPTS))
                .isEqualTo(1);
            assertThat(service.verifyCode(server, EMAIL, SIGN_IN, code)).isTrue();
            assertThat(service.matchesCode(EMAIL, SIGN_IN, code)).isFalse();
        }
    }

    @SqlContractTest
    void exhaustingTheBudgetAnnouncesTheLockoutOnceAndStopsSendingUntilTheWindowEnds(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            AuthService service = service(database);
            int codes = configuration.getEmailCodeFailureLimit() / OneTimeCodeConditions.MAX_FAILED_ATTEMPTS;
            for (int code = 0; code < codes; code++) {
                service.sendUserLoginCode(server, EMAIL);
                for (int attempt = 0; attempt < OneTimeCodeConditions.MAX_FAILED_ATTEMPTS; attempt++) {
                    assertThat(service.verifyCode(server, EMAIL, SIGN_IN, "not-the-code")).isFalse();
                }
                database.clock().advance(Duration.ofSeconds(configuration.getEmailCodeCooldownSeconds()));
            }

            service.sendUserLoginCode(server, EMAIL);

            verify(emailService, times(codes)).send(anyString(), any(), anyString());
            verify(operatorNotice).publish(LoginLockoutNotice.MESSAGE, "m***@example.com", "24 hours");
            verify(operatorNotice).publish(anyString(), any(), any());

            database.clock().advance(Duration.ofSeconds(configuration.getEmailCodeFailureWindowSeconds()));
            service.sendUserLoginCode(server, EMAIL);

            verify(emailService, times(codes + 1)).send(anyString(), any(), anyString());
        }
    }

    @SqlContractTest
    void guessesAgainstAnUnknownAddressStoreAndAnnounceNothing(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            AuthService service = service(database);

            for (int attempt = 0; attempt <= configuration.getEmailCodeFailureLimit(); attempt++) {
                assertThat(service.verifyCode(server, "nobody@example.com", SIGN_IN, "000000")).isFalse();
            }
            assertThat(service.verifyCode(server, "n".repeat(300), SIGN_IN, "000000")).isFalse();
            assertThat(service.verifyCode(server, " ", SIGN_IN, "000000")).isFalse();

            assertThat(database.dsl().fetchCount(AUTH_CODES)).isZero();
            verifyNoInteractions(emailService, operatorNotice);
        }
    }

    @SqlContractTest
    void aSignInCodeProvesNothingElse(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            AuthService service = service(database);

            service.sendUserLoginCode(server, EMAIL);

            String code = sentCode(EMAIL);
            for (AuthCodePurpose other : EnumSet.complementOf(EnumSet.of(SIGN_IN))) {
                assertThat(service.verifyCode(server, EMAIL, other, code)).isFalse();
            }
            assertThat(service.verifyCode(server, EMAIL, SIGN_IN, code)).isTrue();
        }
    }

    @SqlContractTest
    void askingForOneKindOfCodeNeverHoldsBackAnother(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            AuthService service = service(database);

            service.sendUserLoginCode(server, EMAIL);
            for (SignedInCode code : SignedInCode.values()) {
                code.send(service, server, EMAIL);
            }

            verify(emailService, times(1 + SignedInCode.values().length)).send(eq(EMAIL), any(), anyString());
        }
    }

    @SqlContractTest
    void aSecondRequestWhileTheFirstCodeStillWorksSendsNothingAndIsNoError(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            AuthService service = service(database);

            for (SignedInCode code : SignedInCode.values()) {
                code.send(service, server, code.address());
                code.send(service, server, code.address());

                verify(emailService).send(eq(code.address()), any(), anyString());
            }
        }
    }

    @SqlContractTest
    void aUsedUpCodeInItsCooldownTellsASignedInPersonHowLongToWait(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            AuthService service = service(database);

            for (SignedInCode code : SignedInCode.values()) {
                code.send(service, server, code.address());
                for (int attempt = 0; attempt < OneTimeCodeConditions.MAX_FAILED_ATTEMPTS; attempt++) {
                    service.verifyCode(server, code.address(), code.purpose, "not-the-code");
                }
            }
            database.clock().advance(Duration.ofSeconds(20));

            for (SignedInCode code : SignedInCode.values()) {
                assertWaits(() -> code.send(service, server, code.address()), Duration.ofSeconds(40));
            }
        }
    }

    @SqlContractTest
    void anExpiredCodeInItsCooldownTellsASignedInPersonToWait(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            configuration.setEmailCodeExpiry(30);
            AuthService service = service(database);
            for (SignedInCode code : SignedInCode.values()) {
                code.send(service, server, code.address());
            }
            database.clock().advance(Duration.ofSeconds(30));

            for (SignedInCode code : SignedInCode.values()) {
                assertWaits(() -> code.send(service, server, code.address()), Duration.ofSeconds(60));
            }
        }
    }

    @SqlContractTest
    void aLockedOutAddressTellsASignedInPersonButNotAnAnonymousOne(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory, new RetryInjection())) {
            configuration.setEmailCodeFailureLimit(OneTimeCodeConditions.MAX_FAILED_ATTEMPTS);
            AuthService service = service(database);
            service.sendUserLoginCode(server, EMAIL);
            for (int attempt = 0; attempt < OneTimeCodeConditions.MAX_FAILED_ATTEMPTS; attempt++) {
                service.verifyCode(server, EMAIL, SIGN_IN, "not-the-code");
            }
            for (SignedInCode code : SignedInCode.values()) {
                code.send(service, server, code.address());
                for (int attempt = 0; attempt < OneTimeCodeConditions.MAX_FAILED_ATTEMPTS; attempt++) {
                    service.verifyCode(server, code.address(), code.purpose, "not-the-code");
                }
            }
            database.clock().advance(Duration.ofHours(1));

            assertThatCode(() -> service.sendUserLoginCode(server, EMAIL)).doesNotThrowAnyException();
            for (SignedInCode code : SignedInCode.values()) {
                assertWaits(() -> code.send(service, server, code.address()), Duration.ofHours(23));
            }
            verify(emailService, times(1 + SignedInCode.values().length)).send(anyString(), any(), anyString());
        }
    }

    @SqlContractTest
    void anUnusableAddressIsAnInvalidArgument(DialectTarget target) {
        try (SqlTestDatabase database = SqlTestDatabase.start(target, dataDirectory)) {
            AuthService service = service(database);

            assertThatThrownBy(() -> service.sendUserLoginCode(server, " ")).isInstanceOf(ValidationException.class);

            assertThat(database.dsl().fetchCount(AUTH_CODES)).isZero();
        }
    }

    private String sentCode(String address) {
        ArgumentCaptor<String> consoleLine = ArgumentCaptor.forClass(String.class);
        verify(emailService).send(eq(address), any(), consoleLine.capture());
        return consoleLine.getValue().replaceAll("^.*: (\\d+) \\(.*$", "$1");
    }

    private static void assertWaits(ThrowingCallable request, Duration wait) {
        assertThatThrownBy(request).isInstanceOfSatisfying(TooManyRequestsException.class, refused -> {
            assertThat(refused.getMachineCode()).isEqualTo(AuthFailures.TOO_MANY_ATTEMPTS);
            assertThat(refused.retryAfter()).contains(wait);
        });
    }

    private enum SignedInCode {
        CHANGE(AuthCodePurpose.EMAIL_CHANGE) {
            @Override
            void send(AuthService service, Server server, String email) {
                service.sendEmailChangeCode(server, email);
            }
        },
        APPROVAL(AuthCodePurpose.EMAIL_CHANGE_APPROVAL) {
            @Override
            void send(AuthService service, Server server, String email) {
                service.sendEmailChangeApprovalCode(server, email);
            }
        },
        CONFIRMATION(AuthCodePurpose.SIGN_IN_METHOD_CONFIRMATION) {
            @Override
            void send(AuthService service, Server server, String email) {
                service.sendSignInMethodConfirmationCode(server, email);
            }
        };

        private final AuthCodePurpose purpose;

        SignedInCode(AuthCodePurpose purpose) {
            this.purpose = purpose;
        }

        abstract void send(AuthService service, Server server, String email);

        String address() {
            return name().toLowerCase(Locale.ROOT) + "@example.com";
        }
    }

    private AuthService service(SqlTestDatabase database) {
        return new AuthService(emailService, AuthRepositories.on(database).authCodes(), configuration,
            new OneTimeCodeCodec(() -> "secret"), new LoginLockoutNotice(operatorNotice, configuration),
            new CredentialAttempts(new BucketPool()), database.unitOfWork(), database.clock());
    }
}
