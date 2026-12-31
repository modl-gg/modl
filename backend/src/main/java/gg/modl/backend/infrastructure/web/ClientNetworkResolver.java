package gg.modl.backend.infrastructure.web;

import gg.modl.address.AddressScope;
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
        return hidesItsClient(request) ? ClientNetwork.unidentifiedBehind(peerNetwork) : ClientNetwork.identifiedBy(peerNetwork);
    }

    public ClientNetwork publicNetwork(HttpServletRequest request) {
        String peerNetwork = clientIpResolver.resolveNetwork(request);
        return AddressScope.isPublicLiteral(clientIpResolver.resolve(request))
            ? ClientNetwork.identifiedBy(peerNetwork)
            : ClientNetwork.unidentifiedBehind(peerNetwork);
    }

    private boolean hidesItsClient(HttpServletRequest request) {
        return ForwardedHeaders.present(request)
            && !instanceProperties.trustsProxyHeaders()
            && !AddressScope.isPublicLiteral(clientIpResolver.resolve(request));
    }
}
