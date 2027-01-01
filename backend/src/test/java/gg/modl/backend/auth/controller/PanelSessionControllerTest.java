package gg.modl.backend.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.AccountOffboarding;
import gg.modl.backend.auth.AuthConfiguration;
import gg.modl.backend.auth.repository.PanelSession;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.session.PanelSessionIssuer;
import gg.modl.backend.auth.session.SessionPublicId;
import gg.modl.backend.auth.session.SessionService;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.infrastructure.util.CookieUtil;
import gg.modl.backend.instance.InstanceService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.PanelSessionsResponse;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class PanelSessionControllerTest {
    private final Server server = TestServers.server("Alpha", "owner@example.com");
    private final SessionService sessionService = mock(SessionService.class);
    private final AccountOffboarding accountOffboarding = mock(AccountOffboarding.class);
    private final PanelSessionController controller = new PanelSessionController(sessionService, accountOffboarding,
        new PanelSessionIssuer(new CookieUtil(new AuthConfiguration()), mock(InstanceService.class), mock(ApplicationEventPublisher.class)));

    @Test
    void revokeSessionReturnsNotFoundWhenPublicIdUnknown() {
        AuthSessionData currentSession = session(Instant.now());
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/v1/panel/auth/sessions/pub-unknown");
        request.setAttribute(RequestAttribute.SERVER, server);
        request.setAttribute(RequestAttribute.SESSION, currentSession);
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResourceNotFoundException missing = assertThrows(ResourceNotFoundException.class,
            () -> controller.revokeSession(request, response, "pub-unknown"));
        assertEquals("NOT_FOUND", missing.getMachineCode());
        verify(sessionService).revokeOwnSession(server, "staff@example.com", "pub-unknown");
        assertEquals(0, response.getCookies().length);
    }

    @Test
    void revokeSessionInvalidatesResolvedSessionWithoutClearingCookieForOtherDevice() {
        AuthSessionData currentSession = session(Instant.now());
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/v1/panel/auth/sessions/pub-2");
        request.setAttribute(RequestAttribute.SERVER, server);
        request.setAttribute(RequestAttribute.SESSION, currentSession);
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(sessionService.revokeOwnSession(server, "staff@example.com", "pub-2")).thenReturn(true);

        assertEquals(200, controller.revokeSession(request, response, "pub-2").getStatusCode().value());
        assertEquals(0, response.getCookies().length);
    }

    @Test
    void revokeCurrentSessionClearsCookie() {
        AuthSessionData currentSession = session(Instant.now());
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/v1/panel/auth/sessions/pub-1");
        request.setCookies(new Cookie(new AuthConfiguration().getSessionCookieName(), "session-1"));
        request.setAttribute(RequestAttribute.SERVER, server);
        request.setAttribute(RequestAttribute.SESSION, currentSession);
        MockHttpServletResponse response = new MockHttpServletResponse();

        String currentPublicId = SessionPublicId.of("session-1");
        when(sessionService.revokeOwnSession(server, "staff@example.com", currentPublicId)).thenReturn(true);

        assertEquals(200, controller.revokeSession(request, response, currentPublicId).getStatusCode().value());
        assertTrue(response.getCookies().length > 0);
        for (Cookie cookie : response.getCookies()) {
            assertEquals(0, cookie.getMaxAge());
        }
    }

    @Test
    void theSessionListShowsStoredPublicIdsAndMarksTheCurrentOne() {
        Instant createdAt = Instant.parse("2026-11-21T12:00:00.750Z");
        String currentPublicId = SessionPublicId.of("session-1");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/panel/auth/sessions");
        request.setAttribute(RequestAttribute.SERVER, server);
        request.setAttribute(RequestAttribute.SESSION,
            session(createdAt));
        when(sessionService.findAllSessionsForEmail(server, "staff@example.com")).thenReturn(List.of(
            new PanelSession(currentPublicId, "staff@example.com", "digest", "127.0.0.1", "Browser", createdAt, createdAt,
                AuthMethod.EMAIL_CODE, false),
            new PanelSession("other-device", "staff@example.com", "digest", null, null, createdAt, createdAt,
                AuthMethod.PASSWORD, true)));

        PanelSessionsResponse body = controller.getSessions(request).getBody();

        assertEquals(currentPublicId, body.getSessions(0).getId());
        assertTrue(body.getSessions(0).getIsCurrent());
        assertEquals("2026-11-21T12:00:00Z", body.getSessions(0).getCreatedAt());
        assertEquals("other-device", body.getSessions(1).getId());
        assertFalse(body.getSessions(1).getIsCurrent());
    }

    @Test
    void revokeAllSessionsClearsEveryEmailSessionAndCookie() {
        AuthSessionData currentSession = session(Instant.now());
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/v1/panel/auth/sessions");
        request.setCookies(new Cookie(new AuthConfiguration().getSessionCookieName(), "session-1"));
        request.setAttribute(RequestAttribute.SERVER, server);
        request.setAttribute(RequestAttribute.SESSION, currentSession);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertEquals(200, controller.revokeAllSessions(request, response).getStatusCode().value());
        verify(accountOffboarding).revokeSignIns(server, "staff@example.com");
        assertTrue(response.getCookies().length > 0);
    }

    private static AuthSessionData session(Instant createdAt) {
        return new AuthSessionData("session-1", "staff@example.com", createdAt, createdAt, AuthMethod.EMAIL_CODE, false);
    }
}
