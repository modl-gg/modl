package gg.modl.backend.realtime.auth;

import gg.modl.backend.auth.session.SessionService;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.util.CookieUtil;
import gg.modl.backend.infrastructure.web.HttpOrigin;
import gg.modl.backend.infrastructure.web.SameOriginPolicy;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.PanelLocations;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PanelUrlNotice {
    static final String MISCONFIGURED_PANEL_URL_NOTICE =
        "Refused a panel live-update connection from {}. The panel URL is {}: open the panel there, or change the Panel URL in "
            + PanelLocations.PANEL_SETTINGS + ".";

    private final SameOriginPolicy sameOriginPolicy;
    private final SessionService sessionService;
    private final CookieUtil cookieUtil;
    private final InstanceContext instanceContext;
    private final OperatorNotice operatorNotice;
    private final AtomicBoolean announced = new AtomicBoolean();

    public void announceRefused(HttpHeaders headers, @Nullable HttpOrigin requestOrigin) {
        if (announced.get() || requestOrigin == null) {
            return;
        }
        HttpOrigin.parse(headers.getOrigin())
            .filter(presented -> presented.sameHost(requestOrigin))
            .filter(presented -> isSignedIn(headers))
            .filter(presented -> announced.compareAndSet(false, true))
            .ifPresent(presented -> operatorNotice.publish(
                MISCONFIGURED_PANEL_URL_NOTICE, presented.value(), sameOriginPolicy.publicOrigin().value()));
    }

    private boolean isSignedIn(HttpHeaders headers) {
        List<String> sessionTokens = cookieUtil.sessionTokens(headers.getOrEmpty(HttpHeaders.COOKIE));
        return !sessionService.activeSessionIds(instanceContext.instance(), sessionTokens).isEmpty();
    }
}
