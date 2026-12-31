package gg.modl.backend.realtime.auth;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.auth.AuthConfiguration;
import gg.modl.backend.auth.session.SessionService;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.util.CookieUtil;
import gg.modl.backend.infrastructure.web.HttpOrigin;
import gg.modl.backend.infrastructure.web.SameOriginPolicy;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.PublicUrls;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class PanelUrlNoticeTest {
    private static final HttpOrigin REQUEST_ORIGIN = new HttpOrigin("http", "203.0.113.7", 8080);

    private final AuthConfiguration authConfiguration = new AuthConfiguration();
    private final OperatorNotice operatorNotice = mock(OperatorNotice.class);
    private final SessionService sessions = mock(SessionService.class);
    private final PanelUrlNotice notice = new PanelUrlNotice(
        policy(), sessions, new CookieUtil(authConfiguration), mock(InstanceContext.class), operatorNotice);

    @Test
    void aSignedInPanelAtTheWrongAddressIsNamedOnceEvenAfterStrangersTried() {
        when(sessions.activeSessionIds(any(), eq(List.of("staff")))).thenReturn(Set.of("staff"));

        notice.announceRefused(headers("https://203.0.113.7", null), REQUEST_ORIGIN);
        notice.announceRefused(headers("https://203.0.113.7", "forged"), REQUEST_ORIGIN);
        verify(operatorNotice, never()).publish(anyString(), any(Object[].class));

        notice.announceRefused(headers("https://203.0.113.7", "staff"), REQUEST_ORIGIN);
        notice.announceRefused(headers("http://203.0.113.7:9090", "staff"), REQUEST_ORIGIN);
        verify(operatorNotice, times(1)).publish(eq(PanelUrlNotice.MISCONFIGURED_PANEL_URL_NOTICE),
            eq("https://203.0.113.7"), eq("https://panel.example.com"));
    }

    @Test
    void otherWebsitesNeverReachTheConsoleOrTheSessions() {
        for (String origin : List.of("https://other.example.net", "javascript:alert(1)", "null")) {
            notice.announceRefused(headers(origin, "staff"), REQUEST_ORIGIN);
        }
        notice.announceRefused(headers("https://203.0.113.7", "staff"), null);

        verify(sessions, never()).activeSessionIds(any(), any());
        verify(operatorNotice, never()).publish(anyString(), any(Object[].class));
    }

    private HttpHeaders headers(String origin, String sessionToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.ORIGIN, origin);
        if (sessionToken != null) {
            headers.set(HttpHeaders.COOKIE, authConfiguration.getSessionCookieName() + "=" + sessionToken);
        }
        return headers;
    }

    private static SameOriginPolicy policy() {
        PublicUrls publicUrls = mock(PublicUrls.class);
        when(publicUrls.publicOrigin()).thenReturn(new HttpOrigin("https", "panel.example.com", -1));
        return new SameOriginPolicy(publicUrls);
    }
}
