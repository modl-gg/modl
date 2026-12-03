package gg.modl.backend.instance.setup;

import gg.modl.backend.infrastructure.web.ClientNetwork;
import gg.modl.backend.infrastructure.web.ClientNetworkResolver;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SetupClientResolver {
    private final ClientNetworkResolver clientNetworkResolver;

    public SetupClient resolve(HttpServletRequest request) {
        ClientNetwork network = clientNetworkResolver.network(request);
        return network.identified() ? SetupClient.identifiedBy(network.key()) : SetupClient.unidentified();
    }
}
