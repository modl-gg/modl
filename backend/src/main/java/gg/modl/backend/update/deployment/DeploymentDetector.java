package gg.modl.backend.update.deployment;

import gg.modl.backend.BackendApplication;
import gg.modl.backend.infrastructure.startup.StartRefusedException;
import gg.modl.update.host.EmbeddedHostContract;
import gg.modl.update.version.ReleaseVersion;
import java.io.File;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.system.ApplicationHome;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class DeploymentDetector {
    public static final String PROPERTY = "modl.deployment";
    public static final String EMBEDDED = "embedded";
    public static final String DOCKER = "docker";

    @Bean
    DeploymentProfile deploymentProfile(@Value("${" + PROPERTY + ":}") @Nullable String configured,
                                        ObjectProvider<EmbeddedHostContract.Inputs> embedded) {
        return resolve(configured, embedded.getIfAvailable());
    }

    public static DeploymentProfile resolve(@Nullable String configured, EmbeddedHostContract.@Nullable Inputs embedded) {
        return resolve(configured, System.getenv(LauncherProtocol.ENVIRONMENT), embedded);
    }

    public static DeploymentProfile resolve(@Nullable String configured, @Nullable String launcher,
                                            EmbeddedHostContract.@Nullable Inputs embedded) {
        String given = configured == null ? "" : configured.trim();
        return switch (given.toLowerCase(Locale.ROOT)) {
            case EMBEDDED -> {
                if (embedded == null) {
                    throw new StartRefusedException("modl.deployment is embedded, but no modl plugin started this server");
                }
                yield new DeploymentProfile.Embedded(embedded);
            }
            case DOCKER -> new DeploymentProfile.Docker();
            case "" -> launcher(launcher).<DeploymentProfile>map(DeploymentProfile.SupervisedJar::new)
                .orElseGet(DeploymentProfile.Unmanaged::new);
            default -> throw new StartRefusedException("MODL_DEPLOYMENT is " + given + ", but modl knows only "
                + DOCKER + "; remove it unless this is the Docker image");
        };
    }

    public static DeploymentProfile forCommandLine(@Nullable String configured, Path dataDirectory, ReleaseVersion running,
                                                   Set<String> keyIds, boolean runsFromJar) {
        DeploymentProfile resolved = resolve(configured, System.getenv(LauncherProtocol.ENVIRONMENT), null);
        if (resolved instanceof DeploymentProfile.Unmanaged && runsFromJar) {
            return new DeploymentProfile.SupervisedJar(LauncherProtocol.Descriptor.ofThisLauncher(running, keyIds, dataDirectory));
        }
        return resolved;
    }

    public static Optional<LauncherProtocol.Descriptor> launcher() {
        return launcher(System.getenv(LauncherProtocol.ENVIRONMENT));
    }

    static Optional<LauncherProtocol.Descriptor> launcher(@Nullable String environment) {
        return environment == null ? Optional.empty() : Optional.of(LauncherProtocol.parse(environment));
    }

    public static boolean isDocker(@Nullable String configured) {
        return configured != null && DOCKER.equals(configured.trim().toLowerCase(Locale.ROOT));
    }

    public static boolean runsFromJar() {
        return runningJar() != null;
    }

    public static @Nullable File runningJar() {
        File source = new ApplicationHome(BackendApplication.class).getSource();
        return source != null && source.isFile() && source.getName().endsWith(".jar") ? source : null;
    }
}
