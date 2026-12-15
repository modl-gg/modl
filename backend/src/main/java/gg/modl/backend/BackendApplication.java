package gg.modl.backend;

import gg.modl.backend.cli.DotenvFile;
import gg.modl.backend.cli.InvalidDotenvException;
import gg.modl.backend.cli.ModlCli;
import gg.modl.backend.update.deployment.DeploymentDetector;
import gg.modl.backend.update.deployment.LauncherProtocol;
import gg.modl.backend.update.deployment.LauncherProtocolException;
import gg.modl.backend.update.guard.UpdateFailureListener;
import gg.modl.backend.update.launcher.LauncherChannel;
import gg.modl.backend.update.launcher.LauncherSettings;
import gg.modl.backend.update.launcher.UpdateLauncher;
import java.io.File;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;
import org.springframework.core.env.MapPropertySource;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class BackendApplication {
    private static final String OVERRIDES_SOURCE = "modlOverrides";
    private static final int CONFIGURATION_ERROR = 1;

    public static void main(String[] args) {
        Map<String, Object> dotenv;
        Optional<LauncherProtocol.Descriptor> launcher;
        try {
            dotenv = DotenvFile.fromWorkingDirectory();
            launcher = DeploymentDetector.launcher();
        } catch (InvalidDotenvException | LauncherProtocolException e) {
            System.err.println("modl cannot start: " + e.getMessage());
            System.exit(CONFIGURATION_ERROR);
            return;
        }
        if (launcher.isPresent()) {
            LauncherChannel.install(System.in);
            run(args, launcher.get().childProperties(dotenv));
            return;
        }
        LauncherSettings settings = LauncherSettings.resolve(args, dotenv);
        File jar = DeploymentDetector.runningJar();
        if (jar == null || DeploymentDetector.isDocker(settings.deployment())) {
            run(args, dotenv);
            return;
        }
        if (!ModlCli.handles(args)) {
            System.exit(UpdateLauncher.superviseServer(args, settings, jar.toPath()));
            return;
        }
        int code = UpdateLauncher.runCommand(args, settings, jar.toPath());
        System.exit(code == UpdateLauncher.IN_PROCESS ? ModlCli.run(args, dotenv) : code);
    }

    private static void run(String[] args, Map<String, Object> properties) {
        if (ModlCli.handles(args)) {
            System.exit(ModlCli.run(args, properties));
            return;
        }
        application(properties).run(args);
    }

    public static SpringApplication application(Map<String, Object> highestPriorityProperties) {
        SpringApplication application = new SpringApplication(BackendApplication.class);
        application.addListeners(new HighestPriorityProperties(Map.copyOf(highestPriorityProperties)), new UpdateFailureListener());
        return application;
    }

    private record HighestPriorityProperties(Map<String, Object> properties)
        implements ApplicationListener<ApplicationEnvironmentPreparedEvent>, Ordered {
        private static final int BEFORE_ENVIRONMENT_POST_PROCESSORS = Ordered.HIGHEST_PRECEDENCE + 5;

        @Override
        public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
            if (!properties.isEmpty()) {
                event.getEnvironment().getPropertySources().addFirst(new MapPropertySource(OVERRIDES_SOURCE, properties));
            }
        }

        @Override
        public int getOrder() {
            return BEFORE_ENVIRONMENT_POST_PROCESSORS;
        }
    }
}
