package gg.modl.backend.auth.controller;

import gg.modl.backend.auth.AccountOffboarding;
import gg.modl.backend.auth.AuthFailures;
import gg.modl.backend.auth.AuthResponseMessage;
import gg.modl.backend.auth.repository.PanelSession;
import gg.modl.backend.auth.session.PanelSessionIssuer;
import gg.modl.backend.auth.session.SessionPublicId;
import gg.modl.backend.auth.session.SessionService;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.PanelAuthResponse;
import gg.modl.proto.modl.v1.PanelSessionsResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_AUTH)
@RequiredArgsConstructor
public class PanelSessionController {
    private final SessionService sessionService;
    private final AccountOffboarding accountOffboarding;
    private final PanelSessionIssuer panelSessionIssuer;

    @GetMapping("/sessions")
    public ResponseEntity<PanelSessionsResponse> getSessions(HttpServletRequest request) {
        String email = RequestUtil.requireSessionEmail(request);

        Server server = RequestUtil.getRequestServer(request);
        List<PanelSession> sessions = sessionService.findAllSessionsForEmail(server, email);

        return ResponseEntity.ok(PanelAuthProtoMapper.toSessionsResponse(sessions, currentPublicId(request)));
    }

    @DeleteMapping("/sessions/{publicId}")
    public ResponseEntity<PanelAuthResponse> revokeSession(
        HttpServletRequest request,
        HttpServletResponse response,
        @PathVariable String publicId) {

        String email = RequestUtil.requireSessionEmail(request);

        Server server = RequestUtil.getRequestServer(request);
        if (!sessionService.revokeOwnSession(server, email, publicId)) {
            throw AuthFailures.sessionNotFound();
        }

        expireCookiesIfCurrentSession(request, response, publicId);

        return ResponseEntity.ok(PanelAuthProtoMapper.toAuthResponse(true, AuthResponseMessage.LOGOUT_SUCCESS));
    }

    @DeleteMapping("/sessions")
    public ResponseEntity<PanelAuthResponse> revokeAllSessions(HttpServletRequest request, HttpServletResponse response) {
        String email = RequestUtil.requireSessionEmail(request);

        Server server = RequestUtil.getRequestServer(request);
        accountOffboarding.revokeSignIns(server, email);
        panelSessionIssuer.expire(request, response);

        return ResponseEntity.ok(PanelAuthProtoMapper.toAuthResponse(true, AuthResponseMessage.LOGOUT_SUCCESS));
    }

    private void expireCookiesIfCurrentSession(HttpServletRequest request, HttpServletResponse response, String publicId) {
        if (publicId.equals(currentPublicId(request))) {
            panelSessionIssuer.expire(request, response);
        }
    }

    private static String currentPublicId(HttpServletRequest request) {
        return SessionPublicId.of(RequestUtil.requireSession(request).getId());
    }
}
