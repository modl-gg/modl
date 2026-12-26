package gg.modl.backend.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.WebAuthnService;
import gg.modl.backend.auth.WebAuthnService.StartAuthenticationResult;
import gg.modl.backend.auth.controller.WebAuthnController.LoginStartRequest;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.signin.Reauthentication;
import gg.modl.backend.auth.signin.SignInClientResolver;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.json.JsonMapper;

class WebAuthnControllerTest {
    private static final StartAuthenticationResult STARTED = new StartAuthenticationResult("challenge-id", "{\"publicKey\":{}}");

    private final Server server = TestServers.server("Alpha", "owner@example.com");
    private final WebAuthnService passkeys = mock(WebAuthnService.class);
    private final WebAuthnController controller = new WebAuthnController(passkeys, mock(SignInResponder.class),
        mock(SignInClientResolver.class), mock(Reauthentication.class), mock(PermissionService.class), JsonMapper.builder().build());

    @Test
    void anAnonymousSignInNamesNoAccount() {
        when(passkeys.startDiscoverableAuthentication(eq(server), any())).thenReturn(STARTED);

        assertThat(controller.loginStart(request(), null).getBody())
            .isEqualTo(Map.of("challengeId", "challenge-id", "options", Map.of("publicKey", Map.of())));

        verify(passkeys).startDiscoverableAuthentication(eq(server), any());
        verifyNoMoreInteractions(passkeys);
    }

    @Test
    void aSecondFactorChallengeStartsForItsOwnAccount() {
        when(passkeys.startSecondFactorAuthentication(eq(server), any(), eq("token"))).thenReturn(STARTED);

        controller.loginStart(request(), new LoginStartRequest("token"));

        verify(passkeys).startSecondFactorAuthentication(eq(server), any(), eq("token"));
        verifyNoMoreInteractions(passkeys);
    }

    @Test
    void aSessionWaitingForItsSecondFactorStartsForItsOwnAddress() {
        when(passkeys.startAccountAuthentication(eq(server), any(), eq("staff@example.com"))).thenReturn(STARTED);
        MockHttpServletRequest request = request();
        request.setAttribute(RequestAttribute.PENDING_SECOND_FACTOR_SESSION,
            new AuthSessionData("session-1", "staff@example.com", Instant.now(), Instant.now(), AuthMethod.EMAIL_CODE, false));

        controller.loginStart(request, null);

        verify(passkeys).startAccountAuthentication(eq(server), any(), eq("staff@example.com"));
        verifyNoMoreInteractions(passkeys);
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/panel/auth/webauthn/login/start");
        request.setAttribute(RequestAttribute.SERVER, server);
        return request;
    }
}
