package gg.modl.backend.auth.signin;

import gg.modl.backend.infrastructure.rest.RequestHeader;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.infrastructure.web.ClientNetworkResolver;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SignInClientResolver {
    private final ClientIpResolver clientIpResolver;
    private final ClientNetworkResolver clientNetworkResolver;

    public SignInClient resolve(HttpServletRequest request) {
        return new SignInClient(clientIpResolver.resolve(request), request.getHeader(RequestHeader.USER_AGENT),
            clientNetworkResolver.network(request));
    }
}
