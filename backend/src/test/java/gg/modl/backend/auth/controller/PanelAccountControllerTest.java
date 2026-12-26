package gg.modl.backend.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.AuthService;
import gg.modl.backend.auth.data.AuthCodePurpose;
import gg.modl.backend.auth.link.LinkCodeIssue;
import gg.modl.backend.auth.link.MinecraftAccountLinkService;
import gg.modl.backend.auth.password.PasswordHasher;
import gg.modl.backend.auth.password.PasswordVerification;
import gg.modl.backend.auth.repository.StaffCredentialRepository;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.signin.AccountFactors;
import gg.modl.backend.auth.signin.CredentialAttempts;
import gg.modl.backend.auth.signin.Reauthentication;
import gg.modl.backend.auth.signin.SignInClientResolver;
import gg.modl.backend.auth.totp.SecondFactorVerifier;
import gg.modl.backend.infrastructure.exception.BaseApplicationException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.ratelimit.BucketPool;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.infrastructure.web.ClientNetworkResolver;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.service.StaffTwoFactorService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.CredentialProof;
import gg.modl.proto.modl.v1.Staff2faVerifyRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class PanelAccountControllerTest {
    private static final Instant NOW = Instant.parse("2026-11-22T12:00:00Z");
    private static final String EMAIL = "mod@example.com";

    private final Server server = TestServers.server("Server", "owner@example.com");
    private final StaffTwoFactorService staffTwoFactorService = mock(StaffTwoFactorService.class);
    private final MinecraftAccountLinkService linkService = mock(MinecraftAccountLinkService.class);
    private final AccountFactors factors = mock(AccountFactors.class);
    private final SecondFactorVerifier verifier = mock(SecondFactorVerifier.class);
    private final AuthService authService = mock(AuthService.class);
    private final CredentialAttempts attempts = new CredentialAttempts(new BucketPool());
    private final Reauthentication reauthentication = new Reauthentication(
        new PasswordVerification(attempts, mock(StaffCredentialRepository.class), mock(PasswordHasher.class)), factors, verifier, attempts,
        authService, new ImmediateUnitOfWork(), Clock.fixed(NOW, ZoneOffset.UTC));
    private final PanelAccountController controller = new PanelAccountController(linkService, staffTwoFactorService, reauthentication,
        new SignInClientResolver(new ClientIpResolver(),
            new ClientNetworkResolver(new ClientIpResolver(), new InstanceProperties(null, null, null, null, null, null))));

    @Test
    void aFreshSessionGetsALinkCodeWithoutProof() {
        when(factors.totpEnabled(EMAIL)).thenReturn(true);
        when(linkService.issueCode(server, EMAIL)).thenReturn(new LinkCodeIssue("ABCD1234", 600, "/modl link ABCD1234"));

        assertThat(controller.createMinecraftLinkCode(sessionRequest(Duration.ofMinutes(5)), null).getCode()).isEqualTo("ABCD1234");
    }

    @Test
    void anOldSessionNeedsTheAccountProofBeforeALinkCodeIsIssued() {
        when(factors.totpEnabled(EMAIL)).thenReturn(true);

        assertThatThrownBy(() -> controller.createMinecraftLinkCode(sessionRequest(Duration.ofHours(2)), null))
            .isInstanceOfSatisfying(BaseApplicationException.class,
                failure -> assertThat(failure.getMachineCode()).isEqualTo("REAUTHENTICATION_REQUIRED"));
        verify(linkService, never()).issueCode(any(), any());
    }

    @Test
    void anOldSessionWithoutPasswordOrAuthenticatorNeedsACodeSentToItsAddress() {
        when(authService.verifyCode(server, EMAIL, AuthCodePurpose.SIGN_IN_METHOD_CONFIRMATION, "111111")).thenReturn(true);
        when(linkService.issueCode(server, EMAIL)).thenReturn(new LinkCodeIssue("ABCD1234", 600, "/modl link ABCD1234"));

        assertThatThrownBy(() -> controller.createMinecraftLinkCode(sessionRequest(Duration.ofHours(2)), null))
            .isInstanceOfSatisfying(BaseApplicationException.class,
                failure -> assertThat(failure.getMachineCode()).isEqualTo("REAUTHENTICATION_REQUIRED"));
        assertThat(controller.createMinecraftLinkCode(sessionRequest(Duration.ofHours(2)),
            CredentialProof.newBuilder().setCode("111111").build()).getCode()).isEqualTo("ABCD1234");
    }

    private MockHttpServletRequest sessionRequest(Duration age) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/account/minecraft-link");
        request.setAttribute(RequestAttribute.SERVER, server);
        request.setAttribute(RequestAttribute.SESSION,
            new AuthSessionData("id", EMAIL, NOW.minus(age), NOW.plusSeconds(60), AuthMethod.EMAIL_CODE, false));
        return request;
    }

    @Test
    void theSignedInStaffMemberVerifiesTheirOwnLink() {
        when(staffTwoFactorService.verify(server, "token", "mod@example.com")).thenReturn(true);

        assertThat(controller.verifyTwoFactor(body(), request("mod@example.com")).getStatus()).isEqualTo("verified");
    }

    @Test
    void everyRejectionLooksTheSame() {
        assertThatThrownBy(() -> controller.verifyTwoFactor(body(), request("someone@example.com")))
            .isInstanceOf(ResourceNotFoundException.class)
            .extracting(failure -> ((BaseApplicationException) failure).getMachineCode())
            .isEqualTo("TWO_FACTOR_LINK_INVALID");
    }

    private static Staff2faVerifyRequest body() {
        return Staff2faVerifyRequest.newBuilder().setToken("token").build();
    }

    private MockHttpServletRequest request(String sessionEmail) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/account/two-factor/verify");
        request.setAttribute(RequestAttribute.SERVER, server);
        AuthSessionData session = AuthSessionData.builder().email(sessionEmail).build();
        request.setAttribute(RequestAttribute.SESSION, session);
        return request;
    }
}
