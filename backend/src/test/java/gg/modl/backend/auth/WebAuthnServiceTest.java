package gg.modl.backend.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import gg.modl.backend.auth.data.WebAuthnChallenge;
import gg.modl.backend.auth.data.WebAuthnCredential;
import gg.modl.backend.auth.password.PasswordHasher;
import gg.modl.backend.auth.password.PasswordVerification;
import gg.modl.backend.auth.repository.PanelSessionRepository;
import gg.modl.backend.auth.repository.StaffCredentialRepository;
import gg.modl.backend.auth.repository.StaffTotpRepository;
import gg.modl.backend.auth.repository.WebAuthnChallengeRepository;
import gg.modl.backend.auth.repository.WebAuthnCredentialRepository;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.settings.SignInSettings;
import gg.modl.backend.auth.settings.SignInSettingsStub;
import gg.modl.backend.auth.signin.AccountFactors;
import gg.modl.backend.auth.signin.CredentialAttempts;
import gg.modl.backend.auth.signin.CredentialProof;
import gg.modl.backend.auth.signin.Reauthentication;
import gg.modl.backend.auth.signin.SecondFactorChallenge;
import gg.modl.backend.auth.signin.SecondFactorChallenges;
import gg.modl.backend.auth.signin.SignInClient;
import gg.modl.backend.auth.totp.SecondFactorMethod;
import gg.modl.backend.auth.totp.SecondFactorVerifier;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.UnauthorizedException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.infrastructure.web.HttpOrigin;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

class WebAuthnServiceTest {
    private static final HttpOrigin PANEL_ORIGIN = new HttpOrigin("https", "panel.example.com", -1);

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");
    private static final String ACCOUNT = "admin@example.com";
    private static final Pattern CHALLENGE = Pattern.compile("\"challenge\":\"([A-Za-z0-9_-]+)\"");

    private WebAuthnChallengeRepository challengeRepository;
    private WebAuthnCredentialRepository credentialRepository;
    private PanelSessionRepository sessionRepository;
    private PanelActionAuditor auditor;
    private SecondFactorChallenges secondFactorChallenges;
    private PublicUrls publicUrls;
    private WebAuthnService webAuthnService;

    @BeforeEach
    void setUp() {
        challengeRepository = mock(WebAuthnChallengeRepository.class);
        credentialRepository = mock(WebAuthnCredentialRepository.class);
        sessionRepository = mock(PanelSessionRepository.class);
        auditor = mock(PanelActionAuditor.class);
        StaffCredentialRepository passwords = mock(StaffCredentialRepository.class);
        AccountFactors accountFactors = new AccountFactors(passwords, mock(StaffTotpRepository.class), credentialRepository,
            sessionRepository, SignInSettingsStub.with(SignInSettings.DEFAULTS));
        publicUrls = mock(PublicUrls.class);
        when(publicUrls.publicOrigin()).thenReturn(PANEL_ORIGIN);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        CredentialAttempts attempts = new CredentialAttempts(new BucketPool());
        Reauthentication reauthentication = new Reauthentication(
            new PasswordVerification(attempts, passwords, mock(PasswordHasher.class)),
            accountFactors, mock(SecondFactorVerifier.class), attempts, mock(AuthService.class), new ImmediateUnitOfWork(), clock);
        secondFactorChallenges = new SecondFactorChallenges(new IdGenerator());
        webAuthnService = new WebAuthnService(challengeRepository, credentialRepository, publicUrls, accountFactors,
            mock(AccountAuthorization.class), reauthentication, secondFactorChallenges, auditor, new ImmediateUnitOfWork(), clock);
    }

    @Test
    void removingAPasskeyFromAnOldSessionWithoutProofIsRefusedAndKeepsThePasskey() {
        BaseApplicationException refused = assertThrows(BaseApplicationException.class,
            () -> webAuthnService.deleteCredential(server(), sessionCreated(NOW.minus(Duration.ofHours(1))), "id",
                CredentialProof.NONE, SignInClient.unidentified()));

        assertEquals(AuthFailures.REAUTHENTICATION_REQUIRED, refused.getMachineCode());
        verify(credentialRepository, never()).deleteByIdAndEmail(anyString(), anyString());
        verifyNoInteractions(auditor, sessionRepository);
    }

    @Test
    void aFreshSessionRemovesAPasskeyWithoutProof() {
        when(credentialRepository.deleteByIdAndEmail("id", "admin@example.com")).thenReturn(true);

        assertTrue(webAuthnService.deleteCredential(server(), sessionCreated(NOW), "id", CredentialProof.NONE,
            SignInClient.unidentified()));
        verify(sessionRepository).clearSecondFactorVerified("admin@example.com");
        verify(auditor).recordStaffAction(any(), eq("admin@example.com"), eq("Removed a passkey"));
    }

    @Test
    void removingAPasskeyThatIsGoneLeavesNoAuditEntry() {
        assertFalse(webAuthnService.deleteCredential(server(), sessionCreated(NOW), "id", CredentialProof.NONE,
            SignInClient.unidentified()));

        verifyNoInteractions(auditor, sessionRepository);
    }

    @Test
    void registrationIsRefusedOnceTheAccountHasTheMostPasskeys() {
        when(credentialRepository.countByEmail("admin@example.com")).thenReturn(WebAuthnService.MAX_PASSKEYS_PER_ACCOUNT);

        ConflictException refused = assertThrows(ConflictException.class,
            () -> webAuthnService.startRegistration(server(), PANEL_ORIGIN, "Admin@Example.com"));

        assertEquals(AuthFailures.PASSKEY_LIMIT_REACHED, refused.getMachineCode());
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void theLastAllowedPasskeyCanStillBeRegistered() {
        when(credentialRepository.countByEmail("admin@example.com")).thenReturn(WebAuthnService.MAX_PASSKEYS_PER_ACCOUNT - 1);

        WebAuthnService.StartRegistrationResult result =
            webAuthnService.startRegistration(server(), PANEL_ORIGIN, "admin@example.com");

        assertEquals(result.challengeId(), storedChallenge().getId());
    }

    private static AuthSessionData sessionCreated(Instant createdAt) {
        return new AuthSessionData("id", "admin@example.com", createdAt, NOW.plusSeconds(60),
            AuthMethod.EMAIL_CODE, false);
    }

    @Test
    void registrationOptionsRequireUserVerification() {
        WebAuthnService.StartRegistrationResult result =
            webAuthnService.startRegistration(server(), PANEL_ORIGIN, "admin@example.com");

        assertTrue(result.optionsJson().contains("\"userVerification\":\"required\""));
    }

    @Test
    void registrationOptionsRequireADiscoverableCredential() {
        WebAuthnService.StartRegistrationResult result =
            webAuthnService.startRegistration(server(), PANEL_ORIGIN, "admin@example.com");

        assertTrue(result.optionsJson().contains("\"residentKey\":\"required\""));
    }

    @Test
    void registrationOptionsUseThePublicUrlHostAsRelyingPartyId() {
        WebAuthnService.StartRegistrationResult result =
            webAuthnService.startRegistration(server(), PANEL_ORIGIN, "admin@example.com");

        assertTrue(result.optionsJson().contains("\"id\":\"panel.example.com\""));
    }

    @Test
    void thePublicUrlHostIsThePasskeyRelyingPartyId() {
        assertEquals(Optional.of("panel.example.com"), webAuthnService.relyingPartyId());
    }

    @Test
    void aPanelUrlOnAnIpAddressOffersNoPasskeysAndRefusesEveryCeremony() {
        HttpOrigin ipPanel = new HttpOrigin("http", "127.0.0.1", 18123);
        when(publicUrls.publicOrigin()).thenReturn(ipPanel);

        assertEquals(Optional.empty(), webAuthnService.relyingPartyId());
        ConflictException registration = assertThrows(ConflictException.class,
            () -> webAuthnService.startRegistration(server(), ipPanel, "admin@example.com"));
        ConflictException signIn = assertThrows(ConflictException.class,
            () -> webAuthnService.startDiscoverableAuthentication(server(), ipPanel));

        assertEquals(AuthFailures.PASSKEY_ADDRESS_UNSUPPORTED, registration.getMachineCode());
        assertEquals(AuthFailures.PASSKEY_ADDRESS_UNSUPPORTED, signIn.getMachineCode());
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void aPanelUrlOnABracketedIpv6AddressOffersNoPasskeys() {
        when(publicUrls.publicOrigin()).thenReturn(HttpOrigin.parseExact("https://[2001:db8::7]").orElseThrow());

        assertEquals(Optional.empty(), webAuthnService.relyingPartyId());
    }

    @Test
    void discoverableAuthenticationOptionsRequireUserVerification() {
        WebAuthnService.StartAuthenticationResult result =
            webAuthnService.startDiscoverableAuthentication(server(), PANEL_ORIGIN);

        assertTrue(result.optionsJson().contains("\"userVerification\":\"required\""));
    }

    @Test
    void theStoredChallengeIsBoundToTheNormalizedEmailForFiveMinutes() {
        WebAuthnService.StartRegistrationResult result =
            webAuthnService.startRegistration(server(), PANEL_ORIGIN, "Admin@Example.com");

        WebAuthnChallenge stored = storedChallenge();
        assertEquals(result.challengeId(), stored.getId());
        assertEquals("admin@example.com", stored.getEmail());
        assertEquals(NOW.plusSeconds(300), stored.getExpiresAt());
    }

    @Test
    void aDiscoverableChallengeNamesNoAccount() {
        webAuthnService.startDiscoverableAuthentication(server(), PANEL_ORIGIN);

        assertNull(storedChallenge().getEmail());
    }

    @Test
    void aSecondFactorChallengeAssertionListsTheAccountsPasskeysAndIsBoundToItsEmail() {
        when(credentialRepository.findByEmail("owner@example.com")).thenReturn(List.of(new WebAuthnCredential(
            "row", "owner@example.com", "AQID", new byte[] {1}, 0, "BAUG", "Security key", NOW, NOW)));
        SecondFactorChallenge challenge = secondFactorChallenges.open("owner@example.com", AuthMethod.EMAIL_CODE, null,
            List.of(SecondFactorMethod.PASSKEY));

        WebAuthnService.StartAuthenticationResult result =
            webAuthnService.startSecondFactorAuthentication(server(), PANEL_ORIGIN, challenge.token());

        assertTrue(result.optionsJson().contains("\"allowCredentials\":[{"));
        assertTrue(result.optionsJson().contains("\"id\":\"AQID\""));
        assertEquals("owner@example.com", storedChallenge().getEmail());
    }

    @Test
    void anAssertionForAPendingSessionListsOnlyThatAccountsPasskeysAndIsBoundToItsEmail() {
        when(credentialRepository.findByEmail("owner@example.com")).thenReturn(List.of(new WebAuthnCredential(
            "row", "owner@example.com", "AQID", new byte[] {1}, 0, "BAUG", "Security key", NOW, NOW)));

        WebAuthnService.StartAuthenticationResult result =
            webAuthnService.startAccountAuthentication(server(), PANEL_ORIGIN, "owner@example.com");

        assertTrue(result.optionsJson().contains("\"allowCredentials\":[{"));
        assertTrue(result.optionsJson().contains("\"id\":\"AQID\""));
        assertEquals("owner@example.com", storedChallenge().getEmail());
    }

    @Test
    void aSecondFactorAssertionNeedsAnOpenChallengeThatOffersAPasskey() {
        SecondFactorChallenge codeOnly = secondFactorChallenges.open("owner@example.com", AuthMethod.EMAIL_CODE, null,
            List.of(SecondFactorMethod.TOTP, SecondFactorMethod.RECOVERY_CODE));

        assertThrows(ValidationException.class,
            () -> webAuthnService.startSecondFactorAuthentication(server(), PANEL_ORIGIN, codeOnly.token()));
        assertThrows(ValidationException.class,
            () -> webAuthnService.startSecondFactorAuthentication(server(), PANEL_ORIGIN, "unknown"));
        verifyNoInteractions(challengeRepository, credentialRepository);
    }

    @Test
    void aRenameIsTrimmedAndBlankNamesFallBackToTheDefault() {
        webAuthnService.renameCredential(server(), "admin@example.com", "id", " Laptop ");
        webAuthnService.renameCredential(server(), "admin@example.com", "id", "  ");

        verify(credentialRepository).renameByIdAndEmail("id", "admin@example.com", "Laptop");
        verify(credentialRepository).renameByIdAndEmail("id", "admin@example.com", "Passkey");
    }

    @Test
    void anOverlongNameIsRejectedBeforeAnythingIsWrittenOrConsumed() {
        String overlong = "n".repeat(129);

        assertThrows(ValidationException.class,
            () -> webAuthnService.renameCredential(server(), "admin@example.com", "id", overlong));
        assertThrows(ValidationException.class,
            () -> webAuthnService.finishRegistration(server(), PANEL_ORIGIN,
                new AuthSessionData("id", "admin@example.com", NOW, NOW, AuthMethod.EMAIL_CODE, false),
                "challenge", "{}", overlong));
        verifyNoInteractions(challengeRepository, credentialRepository);
    }

    @Test
    void aMalformedRegistrationResponseIsAnInvalidArgumentAndLeavesTheChallengeUnspent() {
        ValidationException refused = assertThrows(ValidationException.class,
            () -> webAuthnService.finishRegistration(server(), PANEL_ORIGIN, sessionCreated(NOW), "challenge", "{", "Laptop"));

        assertEquals("INVALID_ARGUMENT", refused.getMachineCode());
        verify(challengeRepository, never()).consumeActive(anyString(), any());
        verifyNoInteractions(credentialRepository);
    }

    @Test
    void aMalformedAssertionResponseIsAnInvalidArgumentAndLeavesTheChallengeUnspent() {
        ValidationException refused = assertThrows(ValidationException.class,
            () -> webAuthnService.finishAuthentication(server(), PANEL_ORIGIN, "challenge", "{", email -> true, null));

        assertEquals("INVALID_ARGUMENT", refused.getMachineCode());
        verify(challengeRepository, never()).consumeActive(anyString(), any());
        verifyNoInteractions(credentialRepository);
    }

    @Test
    void aRegistrationThePasskeyLibraryRefusesAnswersOnlyTheFixedMessageAndCode() throws Exception {
        TestAuthenticator authenticator = new TestAuthenticator("panel.example.com", PANEL_ORIGIN.value());
        String challengeId = webAuthnService.startRegistration(server(), PANEL_ORIGIN, "admin@example.com").challengeId();
        WebAuthnChallenge stored = storedChallenge();
        when(challengeRepository.consumeActive(eq(challengeId), any())).thenReturn(Optional.of(stored));
        String response = authenticator.registration("AAAA");

        ValidationException refused = assertThrows(ValidationException.class, () -> webAuthnService.finishRegistration(server(),
            PANEL_ORIGIN, sessionCreated(NOW), challengeId, response, "Laptop"));

        assertEquals(AuthFailures.PASSKEY_REGISTRATION_FAILED, refused.getMachineCode());
        assertEquals(AuthFailures.passkeyRegistrationFailed().getMessage(), refused.getMessage());
        verify(credentialRepository, never()).insertIfAbsent(any());
    }

    @Test
    void anAssertionThePasskeyLibraryRefusesAnswersOnlyTheFixedMessageAndCode() throws Exception {
        TestAuthenticator authenticator = registeredAuthenticator(0);
        String challengeId = discoverableChallenge();
        String response = authenticator.assertion("AAAA", TestAuthenticator.userHandleOf(ACCOUNT));

        UnauthorizedException refused = assertThrows(UnauthorizedException.class, () -> webAuthnService.finishAuthentication(server(),
            PANEL_ORIGIN, challengeId, response, email -> true, null));

        assertEquals(AuthFailures.PASSKEY_VERIFICATION_FAILED, refused.getMachineCode());
        assertEquals(AuthFailures.passkeyVerificationFailed().getMessage(), refused.getMessage());
        verify(credentialRepository, never()).updateUsage(anyString(), anyLong(), any());
    }

    @Test
    void aVerifiedAssertionSignsInTheAccountOfThePasskey() throws Exception {
        TestAuthenticator authenticator = registeredAuthenticator(0);
        String challengeId = discoverableChallenge();
        String response = authenticator.assertion(storedCeremonyChallenge(), TestAuthenticator.userHandleOf(ACCOUNT));
        when(credentialRepository.updateUsage(eq(authenticator.credentialId()), anyLong(), any())).thenReturn(true);

        assertEquals(ACCOUNT, webAuthnService.finishAuthentication(server(), PANEL_ORIGIN, challengeId, response, email -> true, null));
    }

    @Test
    void aVerifiedAssertionForAnAccountWithoutPanelAccessIsRefusedWithItsCode() throws Exception {
        TestAuthenticator authenticator = registeredAuthenticator(0);
        String challengeId = discoverableChallenge();
        String response = authenticator.assertion(storedCeremonyChallenge(), TestAuthenticator.userHandleOf(ACCOUNT));

        ForbiddenException refused = assertThrows(ForbiddenException.class, () -> webAuthnService.finishAuthentication(server(),
            PANEL_ORIGIN, challengeId, response, email -> false, null));

        assertEquals(AuthFailures.PASSKEY_ACCOUNT_NOT_AUTHORIZED, refused.getMachineCode());
        verify(credentialRepository, never()).updateUsage(anyString(), anyLong(), any());
    }

    @Test
    void aPasskeyThisPanelDoesNotKnowIsNotRecognized() throws Exception {
        TestAuthenticator authenticator = new TestAuthenticator("panel.example.com", PANEL_ORIGIN.value());
        String challengeId = discoverableChallenge();
        String response = authenticator.assertion(storedCeremonyChallenge(), TestAuthenticator.userHandleOf(ACCOUNT));

        UnauthorizedException refused = assertThrows(UnauthorizedException.class, () -> webAuthnService.finishAuthentication(server(),
            PANEL_ORIGIN, challengeId, response, email -> true, null));

        assertEquals(AuthFailures.PASSKEY_NOT_RECOGNIZED, refused.getMachineCode());
        verify(credentialRepository, never()).updateUsage(anyString(), anyLong(), any());
    }

    @Test
    void aPasskeyRemovedWhileItSignsInIsNotRecognized() throws Exception {
        TestAuthenticator authenticator = registeredAuthenticator(0);
        String challengeId = discoverableChallenge();
        String response = authenticator.assertion(storedCeremonyChallenge(), TestAuthenticator.userHandleOf(ACCOUNT));

        UnauthorizedException refused = assertThrows(UnauthorizedException.class, () -> webAuthnService.finishAuthentication(server(),
            PANEL_ORIGIN, challengeId, response, email -> true, null));

        assertEquals(AuthFailures.PASSKEY_NOT_RECOGNIZED, refused.getMachineCode());
    }

    @Test
    void theFirstPasskeyIsStoredAuditedAndVerifiesItsSession() throws Exception {
        TestAuthenticator authenticator = new TestAuthenticator("panel.example.com", PANEL_ORIGIN.value());
        AuthSessionData session = sessionCreated(NOW);
        when(credentialRepository.insertIfAbsent(any())).thenReturn(true);

        register(authenticator, session);

        ArgumentCaptor<WebAuthnCredential> stored = ArgumentCaptor.forClass(WebAuthnCredential.class);
        verify(credentialRepository).insertIfAbsent(stored.capture());
        assertEquals(ACCOUNT, stored.getValue().getEmail());
        assertEquals(authenticator.credentialId(), stored.getValue().getCredentialId());
        assertEquals("Laptop", stored.getValue().getName());
        verify(sessionRepository).markSecondFactorVerified(session.publicId());
        verify(auditor).recordStaffAction(any(), eq(ACCOUNT), eq("Added a passkey"));
    }

    @Test
    void anotherPasskeyLeavesAnUnverifiedSessionUnverified() throws Exception {
        when(credentialRepository.countByEmail(ACCOUNT)).thenReturn(1);
        when(credentialRepository.insertIfAbsent(any())).thenReturn(true);

        register(new TestAuthenticator("panel.example.com", PANEL_ORIGIN.value()), sessionCreated(NOW));

        verify(credentialRepository).insertIfAbsent(any());
        verify(sessionRepository, never()).markSecondFactorVerified(anyString());
    }

    @Test
    void anotherPasskeyKeepsAVerifiedSessionVerified() throws Exception {
        AuthSessionData verified = new AuthSessionData("id", ACCOUNT, NOW, NOW.plusSeconds(60), AuthMethod.PASSKEY, true);
        when(credentialRepository.countByEmail(ACCOUNT)).thenReturn(1);
        when(credentialRepository.insertIfAbsent(any())).thenReturn(true);

        register(new TestAuthenticator("panel.example.com", PANEL_ORIGIN.value()), verified);

        verify(sessionRepository).markSecondFactorVerified(verified.publicId());
    }

    @Test
    void aRegistrationStartedByAnotherAccountStoresNothing() {
        AuthSessionData other = new AuthSessionData("id", "other@example.com", NOW, NOW.plusSeconds(60), AuthMethod.EMAIL_CODE, false);

        ValidationException refused = assertThrows(ValidationException.class,
            () -> register(new TestAuthenticator("panel.example.com", PANEL_ORIGIN.value()), other));

        assertEquals(AuthFailures.PASSKEY_REGISTRATION_FAILED, refused.getMachineCode());
        verify(credentialRepository, never()).insertIfAbsent(any());
        verifyNoInteractions(auditor, sessionRepository);
    }

    @Test
    void aPasskeyThatIsAlreadyRegisteredIsAConflictAndVerifiesNothing() {
        assertThrows(ConflictException.class,
            () -> register(new TestAuthenticator("panel.example.com", PANEL_ORIGIN.value()), sessionCreated(NOW)));

        verify(credentialRepository).insertIfAbsent(any());
        verifyNoInteractions(auditor, sessionRepository);
    }

    @Test
    void anExpiredRequestToAddAPasskeyHasItsOwnCode() throws Exception {
        String challengeId = webAuthnService.startRegistration(server(), PANEL_ORIGIN, ACCOUNT).challengeId();
        String response = new TestAuthenticator("panel.example.com", PANEL_ORIGIN.value()).registration(storedCeremonyChallenge());

        ResourceNotFoundException expired = assertThrows(ResourceNotFoundException.class, () -> webAuthnService.finishRegistration(server(),
            PANEL_ORIGIN, sessionCreated(NOW), challengeId, response, "Laptop"));

        assertEquals(AuthFailures.PASSKEY_CEREMONY_EXPIRED, expired.getMachineCode());
        verify(credentialRepository, never()).insertIfAbsent(any());
    }

    @Test
    void aPasskeySignInRequestWorksOnceAndThenHasExpired() throws Exception {
        TestAuthenticator authenticator = registeredAuthenticator(0);
        String challengeId = discoverableChallenge();
        String response = authenticator.assertion(storedCeremonyChallenge(), TestAuthenticator.userHandleOf(ACCOUNT));
        when(credentialRepository.updateUsage(eq(authenticator.credentialId()), anyLong(), any())).thenReturn(true);
        webAuthnService.finishAuthentication(server(), PANEL_ORIGIN, challengeId, response, email -> true, null);

        ResourceNotFoundException used = assertThrows(ResourceNotFoundException.class, () -> webAuthnService.finishAuthentication(server(),
            PANEL_ORIGIN, challengeId, response, email -> true, null));

        assertEquals(AuthFailures.PASSKEY_CEREMONY_EXPIRED, used.getMachineCode());
    }

    @Test
    void aPasskeyOfAnotherAccountCannotConfirmAPendingSession() throws Exception {
        TestAuthenticator authenticator = registeredAuthenticator(0);
        String challengeId = discoverableChallenge();
        String response = authenticator.assertion(storedCeremonyChallenge(), TestAuthenticator.userHandleOf(ACCOUNT));

        BaseApplicationException refused = assertThrows(BaseApplicationException.class, () -> webAuthnService.finishAuthentication(server(),
            PANEL_ORIGIN, challengeId, response, email -> true, "other@example.com"));

        assertEquals(AuthFailures.PASSKEY_OTHER_ACCOUNT, refused.getMachineCode());
        verify(credentialRepository, never()).updateUsage(anyString(), anyLong(), any());
    }

    @Test
    void aCounterThatWentBackwardsIsRefusedAndLoggedAsAPossibleClone() throws Exception {
        TestAuthenticator authenticator = registeredAuthenticator(5);
        String challengeId = discoverableChallenge();
        String response = authenticator.assertion(storedCeremonyChallenge(), TestAuthenticator.userHandleOf(ACCOUNT));
        Logger logger = (Logger) LoggerFactory.getLogger(WebAuthnService.class);
        ListAppender<ILoggingEvent> captured = new ListAppender<>();
        captured.start();
        logger.addAppender(captured);
        try {
            UnauthorizedException refused = assertThrows(UnauthorizedException.class, () -> webAuthnService.finishAuthentication(server(),
                PANEL_ORIGIN, challengeId, response, email -> true, null));

            assertEquals(AuthFailures.PASSKEY_VERIFICATION_FAILED, refused.getMachineCode());
        } finally {
            logger.detachAppender(captured);
        }
        assertTrue(captured.list.stream().anyMatch(event -> event.getLevel() == Level.WARN
            && event.getFormattedMessage().contains(authenticator.credentialId())));
        verify(credentialRepository, never()).updateUsage(anyString(), anyLong(), any());
    }

    private void register(TestAuthenticator authenticator, AuthSessionData session) throws Exception {
        String challengeId = webAuthnService.startRegistration(server(), PANEL_ORIGIN, ACCOUNT).challengeId();
        WebAuthnChallenge stored = storedChallenge();
        when(challengeRepository.consumeActive(eq(challengeId), any())).thenReturn(Optional.of(stored));
        webAuthnService.finishRegistration(server(), PANEL_ORIGIN, session, challengeId,
            authenticator.registration(storedCeremonyChallenge()), "Laptop");
    }

    private TestAuthenticator registeredAuthenticator(long signatureCount) throws Exception {
        TestAuthenticator authenticator = new TestAuthenticator("panel.example.com", PANEL_ORIGIN.value());
        String userHandle = Base64.getUrlEncoder().withoutPadding().encodeToString(TestAuthenticator.userHandleOf(ACCOUNT));
        WebAuthnCredential credential = new WebAuthnCredential("row", ACCOUNT, authenticator.credentialId(),
            authenticator.publicKeyCose(), signatureCount, userHandle, "Security key", NOW, NOW);
        when(credentialRepository.findByCredentialId(authenticator.credentialId())).thenReturn(Optional.of(credential));
        when(credentialRepository.findByUserHandle(userHandle)).thenReturn(Optional.of(credential));
        return authenticator;
    }

    private String discoverableChallenge() {
        String challengeId = webAuthnService.startDiscoverableAuthentication(server(), PANEL_ORIGIN).challengeId();
        WebAuthnChallenge stored = storedChallenge();
        when(challengeRepository.consumeActive(eq(challengeId), any())).thenReturn(Optional.of(stored)).thenReturn(Optional.empty());
        return challengeId;
    }

    private String storedCeremonyChallenge() {
        Matcher challenge = CHALLENGE.matcher(storedChallenge().getChallengeJson());
        assertTrue(challenge.find());
        return challenge.group(1);
    }

    private WebAuthnChallenge storedChallenge() {
        ArgumentCaptor<WebAuthnChallenge> stored = ArgumentCaptor.forClass(WebAuthnChallenge.class);
        verify(challengeRepository).insert(stored.capture());
        return stored.getValue();
    }

    private static Server server() {
        return TestServers.server("server", "admin@example.com");
    }

    @Test
    void passkeysAreAcceptedOnlyFromThePublicOriginOrItsLocalDevelopmentTwin() {
        HttpOrigin otherPort = new HttpOrigin("https", "panel.example.com", 8443);
        HttpOrigin localPanel = new HttpOrigin("http", "localhost", 18080);
        HttpOrigin localVite = new HttpOrigin("http", "localhost", 3000);

        assertFalse(WebAuthnService.isLocalDevelopmentOrigin(PANEL_ORIGIN, otherPort));
        assertTrue(WebAuthnService.isLocalDevelopmentOrigin(localPanel, localVite));
        assertFalse(WebAuthnService.isLocalDevelopmentOrigin(localPanel, new HttpOrigin("http", "evil.example", 3000)));
    }
}
