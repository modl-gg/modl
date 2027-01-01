package gg.modl.backend.infrastructure.overload;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ConnectionLimitConfig implements WebServerFactoryCustomizer<TomcatServletWebServerFactory>, Ordered {
    private static final long HEAP_BYTES_PER_CONNECTION = 512L * 1024;
    private static final int FEWEST_CONNECTIONS = 1_024;
    private static final int MOST_CONNECTIONS = 8_192;

    private final PluginNetworks pluginNetworks;
    private final PublicPort publicPort;

    static int maxConnectionsFor(long maxHeap) {
        return Math.clamp(maxHeap / HEAP_BYTES_PER_CONNECTION, FEWEST_CONNECTIONS, MOST_CONNECTIONS);
    }

    @Override
    public int getOrder() {
        return LOWEST_PRECEDENCE;
    }

    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        factory.setProtocol(CappedHttpProtocol.class.getName());
        factory.addConnectorCustomizers(connector -> {
            if (connector.getProtocolHandler() instanceof CappedHttpProtocol protocol) {
                publicPort.servedBy(protocol);
                protocol.letIn(pluginNetworks);
                protocol.setMaxConnections(maxConnectionsFor(Runtime.getRuntime().maxMemory()));
            }
        });
    }
}
