package gg.modl.backend.embedded;

import gg.modl.backend.BackendApplication;
import gg.modl.backend.infrastructure.util.FailureDescriptions;
import gg.modl.backend.update.deployment.DeploymentDetector;
import gg.modl.update.host.EmbeddedHostContract;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import org.apache.catalina.webresources.TomcatURLStreamHandlerFactory;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

public final class EmbeddedServer implements Function<Map<String, Object>, AutoCloseable> {
    static final String LOG_DIR_PROPERTY = "MODL_LOG_DIR";
    private static final String DEFAULT_LOG_DIR = "logs";
    private static final String LOG_FILE_NAME = "server.log";
    private static final String HOST_INPUTS_BEAN = "embeddedHostInputs";
    private static final String LOCAL_PLUGIN_PORT_BEAN = "localPluginPort";

    @Override
    public AutoCloseable apply(Map<String, Object> input) {
        EmbeddedHostContract.Inputs given = EmbeddedHostContract.Inputs.read(input);
        BeanStartupProgress progress = new BeanStartupProgress(given.progress());
        EmbeddedHostContract.Inputs inputs = given.withProgress(progress);
        ClassLoader serverClassLoader = EmbeddedServer.class.getClassLoader();
        HostLog hostLog = new HostLog(inputs.logSink());
        String logDir = logDirectory(inputs);
        String logFile = logDir + "/" + LOG_FILE_NAME;
        return ServerClassLoader.call(serverClassLoader, () -> start(inputs, progress, hostLog, logDir, logFile, serverClassLoader));
    }

    static String logDirectory(EmbeddedHostContract.Inputs inputs) {
        String configured = inputs.properties().get(LOG_DIR_PROPERTY);
        return configured != null && !configured.isBlank() ? configured : DEFAULT_LOG_DIR;
    }

    private static AutoCloseable start(EmbeddedHostContract.Inputs inputs, BeanStartupProgress progress, HostLog hostLog,
                                       String logDir, String logFile, ClassLoader serverClassLoader) {
        TomcatURLStreamHandlerFactory.disable();
        ServerResources serverResources = new ServerResources(serverClassLoader, JulForwarding.install(serverClassLoader));
        boolean started = false;
        try {
            ConfigurableApplicationContext context = application(inputs, progress, hostLog, logDir, logFile).run();
            progress.finish();
            started = true;
            return new EmbeddedServerHandle(context, serverClassLoader, serverResources);
        } catch (RuntimeException e) {
            String cause = FailureDescriptions.describe(e);
            hostLog.error("The modl server failed to start: " + cause + " (details in " + logFile + ")");
            throw new IllegalStateException(cause, e);
        } finally {
            if (!started) {
                serverResources.release();
            }
        }
    }

    private static SpringApplication application(EmbeddedHostContract.Inputs inputs, BeanStartupProgress progress,
                                                 HostLog hostLog, String logDir, String logFile) {
        SpringApplication application = BackendApplication.application(overrides(inputs, logDir));
        application.setRegisterShutdownHook(false);
        application.setBannerMode(Banner.Mode.OFF);
        application.addListeners(new IsolatedEnvironment(), new EmbeddedLogging(hostLog, logFile));
        application.addInitializers(context -> {
            context.getBeanFactory().registerSingleton(HOST_INPUTS_BEAN, inputs);
            context.getBeanFactory().registerSingleton(LOCAL_PLUGIN_PORT_BEAN, new LocalPluginPort());
            context.getBeanFactory().addBeanPostProcessor(progress);
        });
        return application;
    }

    private static Map<String, Object> overrides(EmbeddedHostContract.Inputs inputs, String logDir) {
        Map<String, Object> overrides = new HashMap<>(inputs.properties());
        overrides.put(LOG_DIR_PROPERTY, logDir);
        overrides.put(DeploymentDetector.PROPERTY, DeploymentDetector.EMBEDDED);
        overrides.put(IsolatedEnvironment.CONFIG_LOCATION_PROPERTY, IsolatedEnvironment.BUNDLED_CONFIG_LOCATION);
        overrides.put("logging.config", EmbeddedLogging.CONFIGURATION);
        overrides.put("logging.register-shutdown-hook", "false");
        overrides.put("server.shutdown", "immediate");
        overrides.put("spring.main.banner-mode", "off");
        return overrides;
    }
}
