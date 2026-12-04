package gg.modl.backend.tunnel;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.core.joran.spi.JoranException;
import java.net.URL;
import org.junit.jupiter.api.Test;

class StandaloneLoggingConfigTest {
    private static final String CLOUDFLARED_LOGGER = "modl.tunnel.cloudflared";

    @Test
    void cloudflaredOutputReachesTheStandaloneConsole() throws JoranException {
        LoggerContext context = standaloneContext();
        try {
            assertThat(context.getLogger(CLOUDFLARED_LOGGER).isInfoEnabled()).isTrue();
            assertThat(context.getLogger("modl.tunnel.other").isInfoEnabled()).isFalse();
        } finally {
            context.stop();
        }
    }

    private static LoggerContext standaloneContext() throws JoranException {
        URL config = StandaloneLoggingConfigTest.class.getClassLoader().getResource("logback-spring.xml");
        assertThat(config).isNotNull();
        LoggerContext context = new LoggerContext();
        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(context);
        configurator.doConfigure(config);
        return context;
    }
}
