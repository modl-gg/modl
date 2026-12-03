package gg.modl.backend.auth;

import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class LoginCodeRequests {
    private final PermissionService permissionService;
    private final AuthService authService;

    @Async("applicationTaskExecutor")
    public void requestLoginCode(Server server, String email) {
        String identity = EmailAddressUtil.normalizeIfValid(email);
        if (identity == null) {
            return;
        }
        try {
            if (permissionService.isAuthorizedEmail(server, identity)) {
                authService.sendUserLoginCode(server, identity);
            }
        } catch (RuntimeException e) {
            log.warn("Could not issue a login code for {}", EmailAddressUtil.mask(email), e);
        }
    }
}
