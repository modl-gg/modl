package gg.modl.backend.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.AccountOffboarding;
import gg.modl.backend.auth.AuthConfiguration;
import gg.modl.backend.auth.AuthFailures;
import gg.modl.backend.auth.AuthService;
import gg.modl.backend.auth.EmailChangeService;
import gg.modl.backend.auth.LoginCodeRequests;
import gg.modl.backend.auth.data.AuthCodePurpose;
import gg.modl.backend.auth.link.PanelLoginLinkService;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.session.IssuedSession;
import gg.modl.backend.auth.session.PanelSessionIssuer;
import gg.modl.backend.auth.session.SessionService;
import gg.modl.backend.auth.settings.SignInSettingsService;
import gg.modl.backend.auth.signin.Reauthentication;
import gg.modl.backend.auth.signin.SignInAttempt;
import gg.modl.backend.auth.signin.SignInClient;
import gg.modl.backend.auth.signin.SignInClientResolver;
import gg.modl.backend.auth.signin.SignInCompletion;
import gg.modl.backend.auth.signin.SignInOutcome;
import gg.modl.backend.email.EmailService;
import gg.modl.backend.infrastructure.exception.UnauthorizedException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.infrastructure.util.CookieUtil;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.infrastructure.web.ClientNetworkResolver;
import gg.modl.backend.instance.InstanceProperties;
import gg.modl.backend.instance.InstanceService;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.service.StaffProfileService;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.PanelAuthResponse;
import gg.modl.proto.modl.v1.PanelConsumeLoginLinkRequest;
import gg.modl.proto.modl.v1.PanelSendEmailCodeRequest;
import gg.modl.proto.modl.v1.PanelUpdateEmailWithCodeRequest;
import gg.modl.proto.modl.v1.PanelVerifyEmailCodeRequest;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class PanelAuthControllerTest {
    private static final InstanceProperties NO_PROXY = new InstanceProperties(null, null, null, null, null, null);

    private final LoginCodeRequests loginCodeRequests = mock(LoginCodeRequests.class);
    private final SignInCompletion signInCompletion = mock(SignInCompletion.class);
    private final SignInSettingsService signInSettings = mock(SignInSettingsService.class);

    @Test
    void logoutInvalidatesOnlyTheKeyVerifiedSessionAndExpiresTheCookie() {
        AuthConfiguration authConfiguration = new AuthConfiguration();
        authConfiguration.setSessionCookieName("MODL_SESSION");
        SessionService sessionService = mock(SessionService.class);
        PanelAuthController controller = createController(authConfiguration, sessionService);
        Server server = server();
        AuthSessionData session = new AuthSessionData("session-1", "staff@example.com", Instant.now(), Instant.now(), AuthMethod.EMAIL_CODE, false);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/auth/logout");
        request.setAttribute(RequestAttribute.SERVER, server);
        request.setAttribute(RequestAttribute.SESSION, session);
        request.setCookies(
            new Cookie("MODL_SESSION", "session-1"),
            new Cookie("MODL_SESSION", "someone-elses-session")
        );
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.logout(request, response);

        verify(sessionService).invalidateSession(server, "session-1");
        verify(sessionService, never()).invalidateSession(server, "someone-elses-session");
        assertEquals(0, response.getCookie("MODL_SESSION").getMaxAge());
    }

    @Test
    void logoutWithoutAVerifiedSessionOnlyExpiresTheCookie() {
        AuthConfiguration authConfiguration = new AuthConfiguration();
        authConfiguration.setSessionCookieName("MODL_SESSION");
        SessionService sessionService = mock(SessionService.class);
        PanelAuthController controller = createController(authConfiguration, sessionService);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/auth/logout");
        request.setAttribute(RequestAttribute.SERVER, server());
        request.setCookies(new Cookie("MODL_SESSION", "stolen-cookie"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.logout(request, response);

        verify(sessionService, never()).invalidateSession(any(Server.class), anyString());
        assertEquals(0, response.getCookie("MODL_SESSION").getMaxAge());
    }

    @Test
    void emailChangeMovesTheCredentialsAndRevokesTheRestOfTheOldAddress() {
        AccountOffboarding accountOffboarding = mock(AccountOffboarding.class);
        AuthConfiguration authConfiguration = new AuthConfiguration();
        authConfiguration.setSessionCookieName("MODL_SESSION");
        AuthService authService = mock(AuthService.class);
        SessionService sessionService = mock(SessionService.class);
        StaffProfileService staffProfileService = mock(StaffProfileService.class);
        PermissionService permissionService = mock(PermissionService.class);
        EmailChangeService emailChangeService = new EmailChangeService(
            permissionService,
            authService,
            staffProfileService,
            mock(InstanceService.class),
            new InstanceProperties(null, null, null, null, null, null),
            accountOffboarding,
            signInCompletion,
            mock(EmailService.class),
            mock(Reauthentication.class),
            mock(PanelActionAuditor.class),
            new ImmediateUnitOfWork()
        );
        PanelAuthController controller = controller(authService, sessionService, permissionService, emailChangeService, authConfiguration);
        Server server = server();
        Staff staff = new Staff();
        staff.setEmail("new@example.com");
        AuthSessionData currentSession = new AuthSessionData("old-session", "old@example.com", Instant.now(), Instant.now(), AuthMethod.EMAIL_CODE, false);
        AuthSessionData newSession = new AuthSessionData("new-session", "new@example.com", Instant.now(), Instant.now(), AuthMethod.EMAIL_CODE, false);
        MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/v1/panel/auth/email");
        request.setAttribute(RequestAttribute.SERVER, server);
        request.setAttribute(RequestAttribute.SESSION, currentSession);
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(permissionService.isSuperAdmin(server, "old@example.com")).thenReturn(false);
        when(staffProfileService.isStaffEmailInUse(server, "new@example.com", "old@example.com")).thenReturn(false);
        when(authService.matchesCode("new@example.com", AuthCodePurpose.EMAIL_CHANGE, "123456")).thenReturn(true);
        when(authService.verifyCode(server, "new@example.com", AuthCodePurpose.EMAIL_CHANGE, "123456")).thenReturn(true);
        when(staffProfileService.applyStaffEmailChange(server, "old@example.com", "new@example.com")).thenReturn(Optional.of(staff));
        when(signInCompletion.continueAfterIdentityMove(eq(server), eq(currentSession), eq("new@example.com"), any(SignInClient.class)))
            .thenReturn(new IssuedSession(newSession, "new-session-key"));

        PanelAuthResponse body = controller.updateEmail(request, response, PanelUpdateEmailWithCodeRequest.newBuilder()
            .setNewEmail("new@example.com")
            .setCode("123456")
            .build()).getBody();

        verify(accountOffboarding).transferIdentity(server, "old@example.com", "new@example.com");
        verify(signInCompletion).continueAfterIdentityMove(eq(server), eq(currentSession), eq("new@example.com"), any(SignInClient.class));
        assertEquals("new-session-key", body.getSessionKey());
        assertEquals("new-session", response.getCookie("MODL_SESSION").getValue());
    }

    @Test
    void anUnknownOrSpentLoginLinkIsRefusedWithItsCode() {
        PanelAuthController controller = createController(new AuthConfiguration(), mock(SessionService.class));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/auth/link");
        request.setAttribute(RequestAttribute.SERVER, server());

        UnauthorizedException refused = assertThrows(UnauthorizedException.class, () -> controller.consumeLoginLink(request,
            new MockHttpServletResponse(), PanelConsumeLoginLinkRequest.newBuilder().setToken("spent").build()));

        assertEquals(AuthFailures.LOGIN_LINK_INVALID, refused.getMachineCode());
        verify(signInCompletion, never()).complete(any(), any(), any());
    }

    @Test
    void verifiedEmailCodeReturnsTheIssuedSessionKey() {
        AuthConfiguration authConfiguration = new AuthConfiguration();
        authConfiguration.setSessionCookieName("MODL_SESSION");
        SessionService sessionService = mock(SessionService.class);
        AuthService authService = mock(AuthService.class);
        PermissionService permissionService = mock(PermissionService.class);
        PanelAuthController controller = controller(authService, sessionService, permissionService, mock(EmailChangeService.class), authConfiguration);
        Server server = server();
        AuthSessionData session = new AuthSessionData("session-1", "staff@example.com", Instant.now(), Instant.now(), AuthMethod.EMAIL_CODE, false);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/auth/verify-email-code");
        request.setRemoteAddr("127.0.0.1");
        request.setAttribute(RequestAttribute.SERVER, server);
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(permissionService.isAuthorizedEmail(server, "staff@example.com")).thenReturn(true);
        when(authService.verifySignInCode(eq(server), eq("staff@example.com"), eq("123456"), any(SignInClient.class))).thenReturn(true);
        when(signInCompletion.complete(eq(server), any(SignInAttempt.class), any(SignInClient.class)))
            .thenReturn(new SignInOutcome.Issued(new IssuedSession(session, "issued-key")));

        PanelAuthResponse body = controller.verifyEmailCode(request, response, PanelVerifyEmailCodeRequest.newBuilder()
            .setEmail("staff@example.com")
            .setCode("123456")
            .build()).getBody();

        assertTrue(body.getSuccess());
        assertEquals("issued-key", body.getSessionKey());
        assertEquals("session-1", response.getCookie("MODL_SESSION").getValue());
    }

    @Test
    void sendingALoginCodeAnswersIdenticallyWhetherOrNotTheAccountExists() {
        PanelAuthController controller = createController(new AuthConfiguration(), mock(SessionService.class));
        Server server = server();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/auth/send-email-code");
        request.setAttribute(RequestAttribute.SERVER, server);

        PanelAuthResponse known = controller.sendEmailCode(request,
            PanelSendEmailCodeRequest.newBuilder().setEmail("staff@example.com").build()).getBody();
        PanelAuthResponse unknown = controller.sendEmailCode(request,
            PanelSendEmailCodeRequest.newBuilder().setEmail("nobody@example.com").build()).getBody();

        assertEquals(known, unknown);
        verify(loginCodeRequests).requestLoginCode(server, "staff@example.com");
        verify(loginCodeRequests).requestLoginCode(server, "nobody@example.com");
    }

    @Test
    void anUnknownAccountRunsTheSameVerificationAndGetsTheSameAnswerAsAWrongCode() {
        AuthService authService = mock(AuthService.class);
        PermissionService permissionService = mock(PermissionService.class);
        PanelAuthController controller = controller(authService, mock(SessionService.class), permissionService, mock(EmailChangeService.class), new AuthConfiguration());
        Server server = server();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/auth/verify-email-code");
        request.setAttribute(RequestAttribute.SERVER, server);
        when(permissionService.isAuthorizedEmail(server, "staff@example.com")).thenReturn(true);

        ValidationException wrongCode = assertThrows(ValidationException.class, () -> controller.verifyEmailCode(request,
            new MockHttpServletResponse(), PanelVerifyEmailCodeRequest.newBuilder().setEmail("staff@example.com").setCode("000000").build()));
        ValidationException unknownAccount = assertThrows(ValidationException.class, () -> controller.verifyEmailCode(request,
            new MockHttpServletResponse(), PanelVerifyEmailCodeRequest.newBuilder().setEmail("nobody@example.com").setCode("000000").build()));

        assertEquals(AuthFailures.LOGIN_CODE_INVALID, wrongCode.getMachineCode());
        assertEquals(wrongCode.getMachineCode(), unknownAccount.getMachineCode());
        assertEquals(wrongCode.getStatus(), unknownAccount.getStatus());
        assertEquals(wrongCode.userMessage(), unknownAccount.userMessage());
        verify(authService).verifySignInCode(eq(server), eq("staff@example.com"), eq("000000"), any(SignInClient.class));
        verify(authService).verifySignInCode(eq(server), eq("nobody@example.com"), eq("000000"), any(SignInClient.class));
    }

    private PanelAuthController createController(AuthConfiguration authConfiguration, SessionService sessionService) {
        return controller(mock(AuthService.class), sessionService, mock(PermissionService.class),
            mock(EmailChangeService.class), authConfiguration);
    }

    private PanelAuthController controller(AuthService authService, SessionService sessionService, PermissionService permissionService,
                                           EmailChangeService emailChangeService, AuthConfiguration authConfiguration) {
        PanelSessionIssuer issuer = new PanelSessionIssuer(new CookieUtil(authConfiguration), mock(InstanceService.class),
            mock(ApplicationEventPublisher.class));
        SignInClientResolver clients = new SignInClientResolver(new ClientIpResolver(),
            new ClientNetworkResolver(new ClientIpResolver(), NO_PROXY));
        return new PanelAuthController(
            authService,
            sessionService,
            permissionService,
            issuer,
            new SignInResponder(signInCompletion, clients, issuer),
            clients,
            signInSettings,
            emailChangeService,
            mock(PanelLoginLinkService.class),
            loginCodeRequests
        );
    }

    private Server server() {
        Server server = TestServers.server("Alpha", "owner@example.com");
        server.setId("server_alpha");
        return server;
    }
}
