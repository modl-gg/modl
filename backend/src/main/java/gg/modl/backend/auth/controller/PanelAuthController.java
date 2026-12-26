package gg.modl.backend.auth.controller;

import gg.modl.backend.auth.AuthFailures;
import gg.modl.backend.auth.AuthResponseMessage;
import gg.modl.backend.auth.AuthService;
import gg.modl.backend.auth.EmailChangeService;
import gg.modl.backend.auth.LoginCodeRequests;
import gg.modl.backend.auth.link.PanelLoginLinkService;
import gg.modl.backend.auth.session.AuthMethod;
import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.auth.session.IssuedSession;
import gg.modl.backend.auth.session.PanelSessionIssuer;
import gg.modl.backend.auth.session.SessionService;
import gg.modl.backend.auth.settings.SignInMethod;
import gg.modl.backend.auth.settings.SignInSettingsService;
import gg.modl.backend.auth.signin.SignInAttempt;
import gg.modl.backend.auth.signin.SignInClientResolver;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.PanelAuthResponse;
import gg.modl.proto.modl.v1.PanelConsumeLoginLinkRequest;
import gg.modl.proto.modl.v1.PanelSendEmailCodeRequest;
import gg.modl.proto.modl.v1.PanelUpdateEmailRequest;
import gg.modl.proto.modl.v1.PanelUpdateEmailWithCodeRequest;
import gg.modl.proto.modl.v1.PanelVerifyEmailCodeRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_AUTH)
@RequiredArgsConstructor
public class PanelAuthController {
    private final AuthService authService;
    private final SessionService sessionService;
    private final PermissionService permissionService;
    private final PanelSessionIssuer panelSessionIssuer;
    private final SignInResponder signInResponder;
    private final SignInClientResolver signInClientResolver;
    private final SignInSettingsService signInSettings;
    private final EmailChangeService emailChangeService;
    private final PanelLoginLinkService panelLoginLinkService;
    private final LoginCodeRequests loginCodeRequests;

    @PostMapping("/send-email-code")
    public ResponseEntity<PanelAuthResponse> sendEmailCode(
        HttpServletRequest request,
        @RequestBody PanelSendEmailCodeRequest requestData) {

        signInSettings.requireMethod(SignInMethod.EMAIL_CODE);
        loginCodeRequests.requestLoginCode(RequestUtil.getRequestServer(request), requestData.getEmail());
        return verificationCodeSentResponse();
    }

    @PostMapping("/verify-email-code")
    public ResponseEntity<PanelAuthResponse> verifyEmailCode(
        HttpServletRequest request,
        HttpServletResponse response,
        @RequestBody PanelVerifyEmailCodeRequest requestData) {

        signInSettings.requireMethod(SignInMethod.EMAIL_CODE);
        Server server = RequestUtil.getRequestServer(request);
        boolean valid = authService.verifySignInCode(server, requestData.getEmail(), requestData.getCode(),
            signInClientResolver.resolve(request));
        if (!valid || !permissionService.isAuthorizedEmail(server, requestData.getEmail())) {
            throw AuthFailures.loginCodeInvalid();
        }

        return ResponseEntity.ok(signInResponder.signIn(server, SignInAttempt.of(requestData.getEmail(), AuthMethod.EMAIL_CODE),
            AuthResponseMessage.LOGIN_SUCCESS, request, response));
    }

    @PostMapping("/link")
    public ResponseEntity<PanelAuthResponse> consumeLoginLink(
        HttpServletRequest request,
        HttpServletResponse response,
        @RequestBody PanelConsumeLoginLinkRequest requestData) {

        Server server = RequestUtil.getRequestServer(request);
        String email = panelLoginLinkService.consume(server, requestData.getToken())
            .orElseThrow(AuthFailures::loginLinkInvalid);

        return ResponseEntity.ok(signInResponder.signIn(server, SignInAttempt.of(email, AuthMethod.LOGIN_LINK),
            AuthResponseMessage.LOGIN_SUCCESS, request, response));
    }

    @PostMapping("/logout")
    public ResponseEntity<PanelAuthResponse> logout(HttpServletRequest request, HttpServletResponse response) {
        AuthSessionData session = RequestUtil.getSession(request);
        if (session != null) {
            sessionService.invalidateSession(RequestUtil.getRequestServer(request), session.getId());
        }

        panelSessionIssuer.expire(request, response);

        return ResponseEntity.ok(PanelAuthProtoMapper.toAuthResponse(true, AuthResponseMessage.LOGOUT_SUCCESS));
    }

    @PostMapping("/email/send-code")
    public ResponseEntity<PanelAuthResponse> sendEmailChangeCode(
        HttpServletRequest request,
        @RequestBody PanelUpdateEmailRequest requestData) {

        String currentEmail = RequestUtil.requireSessionEmail(request);

        Server server = RequestUtil.getRequestServer(request);
        emailChangeService.sendChangeCode(server, currentEmail, requestData.getNewEmail());

        return ResponseEntity.ok(PanelAuthProtoMapper.toAuthResponse(true, "Verification code sent to new email."));
    }

    @PatchMapping("/email")
    public ResponseEntity<PanelAuthResponse> updateEmail(
        HttpServletRequest request,
        HttpServletResponse response,
        @RequestBody PanelUpdateEmailWithCodeRequest requestData) {

        AuthSessionData session = RequestUtil.requireSession(request);

        Server server = RequestUtil.getRequestServer(request);
        IssuedSession newSession = emailChangeService.changeEmail(
            server, session, requestData.getNewEmail(), requestData.getCode(), SignInProtoMapper.fromProto(requestData.getProof()),
            signInClientResolver.resolve(request));
        panelSessionIssuer.attach(newSession, request, response);

        return ResponseEntity.ok(PanelAuthProtoMapper.toIssuedSessionResponse(AuthResponseMessage.EMAIL_UPDATED, newSession));
    }

    private ResponseEntity<PanelAuthResponse> verificationCodeSentResponse() {
        return ResponseEntity.ok(PanelAuthProtoMapper.toAuthResponse(true, AuthResponseMessage.VERIFICATION_CODE_SENT));
    }
}
