package gg.modl.backend.auth;

import static gg.modl.backend.auth.data.AuthCodePurpose.SIGN_IN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.data.AuthCode;
import gg.modl.backend.auth.repository.AuthCodeRepository;
import gg.modl.backend.auth.signin.CredentialAttempts;
import gg.modl.backend.auth.signin.SignInClient;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.email.EmailHTMLTemplate;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.onetimecode.OneTimeCodeCodec;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;

class AuthServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");
    private static final String EMAIL = "mod@example.com";

    private EmailService emailService;
    private AuthCodeRepository repository;
    private OneTimeCodeCodec codec;
    private LoginLockoutNotice lockoutNotice;
    private UnitOfWork unitOfWork;
    private AuthService service;
    private Server server;

    @BeforeEach
    void setUp() {
        emailService = mock(EmailService.class);
        repository = mock(AuthCodeRepository.class);
        codec = new OneTimeCodeCodec(() -> "secret");
        AuthConfiguration configuration = new AuthConfiguration();
        configuration.setEmailCodeExpiry(600);
        configuration.setEmailCodeCooldownSeconds(60);
        configuration.setEmailCodeFailureLimit(20);
        configuration.setEmailCodeFailureWindowSeconds(Duration.ofHours(24).toSeconds());
        server = TestServers.server("Server", "owner@example.com");
        lockoutNotice = mock(LoginLockoutNotice.class);
        unitOfWork = spy(new ImmediateUnitOfWork());
        service = new AuthService(emailService, repository, configuration, codec, lockoutNotice,
            new CredentialAttempts(new BucketPool()), unitOfWork,
            Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.find(EMAIL, SIGN_IN)).thenReturn(Optional.empty());
    }

    @Test
    void issuingIsAConditionalWriteGuardedByTheCooldownAndAnnouncesTheConfiguredExpiry() {
        when(repository.issue(eq(EMAIL), eq(SIGN_IN), anyString(), any(), any(), any())).thenReturn(true);

        service.sendUserLoginCode(server, EMAIL);

        verify(repository).issue(eq(EMAIL), eq(SIGN_IN), anyString(), eq(NOW),
            eq(NOW.plusSeconds(600)), eq(NOW.minusSeconds(60)));
        ArgumentCaptor<EmailHTMLTemplate.HTMLEmail> email = ArgumentCaptor.forClass(EmailHTMLTemplate.HTMLEmail.class);
        ArgumentCaptor<String> consoleNotice = ArgumentCaptor.forClass(String.class);
        verify(emailService).send(eq(EMAIL), email.capture(), consoleNotice.capture());
        assertThat(email.getValue().body()).contains("This code will expire in 10 minutes.");
        assertThat(consoleNotice.getValue()).endsWith("(valid 10 minutes)");
    }

    @Test
    void aCodeStillInItsCooldownSendsNothing() {
        when(repository.issue(eq(EMAIL), eq(SIGN_IN), anyString(), any(), any(), any())).thenReturn(false);

        service.sendUserLoginCode(server, EMAIL);

        verify(emailService, never()).send(anyString(), any(), anyString());
    }

    @Test
    void anExhaustedFailureBudgetSendsNothingTellsTheOperatorAndRejectsCodesLikeAnyWrongCode() {
        when(repository.find(EMAIL, SIGN_IN)).thenReturn(Optional.of(AuthCode.builder()
            .email(EMAIL).recentFailures(20).failureWindowStartedAt(NOW.minus(Duration.ofHours(23))).build()));

        service.sendUserLoginCode(server, EMAIL);

        assertThat(service.verifyCode(server, EMAIL, SIGN_IN, "123456")).isFalse();
        verify(repository, never()).issue(any(), any(), any(), any(), any(), any());
        verify(emailService, never()).send(anyString(), any(), anyString());
        verify(repository).consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), anyString(), any(), any(), anyInt());
        verify(lockoutNotice, times(2)).announce(EMAIL, NOW.plus(Duration.ofHours(1)), NOW);
    }

    @Test
    void anExpiredFailureWindowNoLongerBlocks() {
        when(repository.find(EMAIL, SIGN_IN)).thenReturn(Optional.of(AuthCode.builder()
            .email(EMAIL).recentFailures(20).failureWindowStartedAt(NOW.minus(Duration.ofHours(25))).build()));
        when(repository.issue(eq(EMAIL), eq(SIGN_IN), anyString(), any(), any(), any())).thenReturn(true);

        service.sendUserLoginCode(server, EMAIL);

        verify(emailService).send(eq(EMAIL), any(), anyString());
        verify(lockoutNotice, never()).announce(any(), any(), any());
    }

    @Test
    void aWrongCodeIsRecordedAgainstTheRollingFailureWindow() {
        when(repository.consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), anyString(), any(), any(), anyInt()))
            .thenReturn(Optional.empty());

        assertThat(service.verifyCode(server, EMAIL, SIGN_IN, "000000")).isFalse();

        verify(repository).consumeIfHashMatches(EMAIL, SIGN_IN, codec.hash("000000"), NOW,
            NOW.minus(Duration.ofHours(24)), 20);
        verify(repository).recordFailedAttempt(EMAIL, SIGN_IN, NOW,
            NOW.minus(Duration.ofHours(24)), NOW.plus(Duration.ofHours(24)));
    }

    @Test
    void theWrongCodeThatReachesTheLimitTellsTheOperator() {
        when(repository.find(EMAIL, SIGN_IN)).thenReturn(Optional.of(AuthCode.builder()
            .email(EMAIL).recentFailures(20).failureWindowStartedAt(NOW).build()));

        assertThat(service.verifyCode(server, EMAIL, SIGN_IN, "000000")).isFalse();

        verify(lockoutNotice).announce(EMAIL, NOW.plus(Duration.ofHours(24)), NOW);
    }

    @Test
    void theRightCodeSignsInWithoutRecordingAFailure() {
        when(repository.consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), eq(codec.hash("123456")), any(), any(), anyInt()))
            .thenReturn(Optional.of(AuthCode.builder().email(EMAIL).build()));

        assertThat(service.verifyCode(server, EMAIL, SIGN_IN, "123456")).isTrue();
        verify(repository, never()).recordFailedAttempt(any(), any(), any(), any(), any());
    }

    @Test
    void aGuessIsJudgedAndCountedInOneUnitThatLocksTheCodeFirst() {
        when(repository.consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), anyString(), any(), any(), anyInt())).thenReturn(Optional.empty());

        assertThat(service.verifyCode(server, EMAIL, SIGN_IN, "000000")).isFalse();

        InOrder order = inOrder(unitOfWork, repository);
        order.verify(unitOfWork).write(ArgumentMatchers.<Supplier<Boolean>>any());
        order.verify(repository).lock(EMAIL, SIGN_IN);
        order.verify(repository).consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), anyString(), any(), any(), anyInt());
        order.verify(repository).recordFailedAttempt(eq(EMAIL), eq(SIGN_IN), any(), any(), any());
        verify(unitOfWork, times(1)).write(ArgumentMatchers.<Supplier<Boolean>>any());
    }

    @Test
    void wrongSignInCodesFromOneNetworkSpendOnlyThatNetworksBudget() {
        when(repository.consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), anyString(), any(), any(), anyInt())).thenReturn(Optional.empty());
        SignInClient attacker = new SignInClient("203.0.113.7", null, ClientNetwork.identifiedBy("203.0.113.0"));
        SignInClient owner = new SignInClient("198.51.100.9", null, ClientNetwork.identifiedBy("198.51.100.0"));
        for (int attempt = 0; attempt < 20; attempt++) {
            assertThat(service.verifySignInCode(server, EMAIL, "000000", attacker)).isFalse();
        }

        assertThatThrownBy(() -> service.verifySignInCode(server, EMAIL, "000000", attacker))
            .isInstanceOf(TooManyRequestsException.class);
        verify(repository, times(20)).recordFailedAttempt(eq(EMAIL), eq(SIGN_IN), any(), any(), any());

        when(repository.consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), eq(codec.hash("123456")), any(), any(), anyInt()))
            .thenReturn(Optional.of(AuthCode.builder().email(EMAIL).build()));
        assertThat(service.verifySignInCode(server, EMAIL, "123456", owner)).isTrue();
    }

    @Test
    void wrongCodesBehindAnUnidentifiedPeerCountOnlyAgainstTheAccountsFailureWindow() {
        when(repository.consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), anyString(), any(), any(), anyInt())).thenReturn(Optional.empty());
        SignInClient attacker = new SignInClient("203.0.113.7", null, ClientNetwork.unidentifiedBehind("192.0.2.1"));
        SignInClient owner = new SignInClient("203.0.113.8", null, ClientNetwork.unidentifiedBehind("192.0.2.1"));
        for (int attempt = 0; attempt < 30; attempt++) {
            assertThat(service.verifySignInCode(server, EMAIL, "000000", attacker)).isFalse();
        }
        verify(repository, times(30)).recordFailedAttempt(eq(EMAIL), eq(SIGN_IN), any(), any(), any());

        when(repository.consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), eq(codec.hash("123456")), any(), any(), anyInt()))
            .thenReturn(Optional.of(AuthCode.builder().email(EMAIL).build()));
        assertThat(service.verifySignInCode(server, EMAIL, "123456", owner)).isTrue();
    }

    @Test
    void aSuccessfulSignInCodeClearsThatNetworksBudget() {
        SignInClient client = new SignInClient("203.0.113.7", null, ClientNetwork.identifiedBy("203.0.113.0"));
        when(repository.consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), anyString(), any(), any(), anyInt())).thenReturn(Optional.empty());
        for (int attempt = 0; attempt < 19; attempt++) {
            service.verifySignInCode(server, EMAIL, "000000", client);
        }
        when(repository.consumeIfHashMatches(eq(EMAIL), eq(SIGN_IN), eq(codec.hash("123456")), any(), any(), anyInt()))
            .thenReturn(Optional.of(AuthCode.builder().email(EMAIL).build()));
        assertThat(service.verifySignInCode(server, EMAIL, "123456", client)).isTrue();

        for (int attempt = 0; attempt < 20; attempt++) {
            service.verifySignInCode(server, EMAIL, "000000", client);
        }
    }
}
