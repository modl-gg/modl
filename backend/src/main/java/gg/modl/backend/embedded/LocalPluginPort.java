package gg.modl.backend.embedded;

import gg.modl.backend.infrastructure.overload.LocalPluginProtocol;
import java.net.Inet6Address;
import java.net.InetAddress;
import org.apache.catalina.connector.Connector;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;

final class LocalPluginPort implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {
    private final LocalPluginProtocol protocol = new LocalPluginProtocol();

    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        Connector connector = new Connector(protocol);
        connector.setPort(protocol.getPort());
        factory.addAdditionalConnectors(connector);
    }

    String url() {
        InetAddress address = protocol.getAddress();
        String literal = address.getHostAddress();
        return "http://" + (address instanceof Inet6Address ? "[" + literal + "]" : literal) + ":" + protocol.getLocalPort();
    }
}
