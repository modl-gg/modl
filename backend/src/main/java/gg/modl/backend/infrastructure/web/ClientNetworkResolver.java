package gg.modl.backend.infrastructure.web;

import gg.modl.backend.instance.InstanceProperties;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ClientNetworkResolver {
    private final ClientIpResolver clientIpResolver;
    private final InstanceProperties instanceProperties;

    public ClientNetwork network(HttpServletRequest request) {
        String peerNetwork = clientIpResolver.resolveNetwork(request);
        boolean forwardedWithoutTrust = ForwardedHeaders.present(request) && !instanceProperties.trustsProxyHeaders();
        return forwardedWithoutTrust ? ClientNetwork.unidentifiedBehind(peerNetwork) : ClientNetwork.identifiedBy(peerNetwork);
    }
}
