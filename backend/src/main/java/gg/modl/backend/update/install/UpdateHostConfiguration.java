package gg.modl.backend.update.install;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.database.backup.UpgradeBackups;
import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.maintenance.MaintenanceOperations;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.deployment.LauncherProtocol.Capability;
import gg.modl.backend.update.install.InstanceRestart.Mode;
import gg.modl.backend.update.launcher.UpdateRestart;
import gg.modl.backend.update.state.InstanceStateRepository;
import gg.modl.update.EmbeddedHostContract;
import gg.modl.update.ReleaseTrust;
import gg.modl.update.UpdateFiles;
import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class UpdateHostConfiguration {
    @Bean
    UpdatePlanner updatePlanner(DeploymentProfile profile, ReleaseBuild build) {
        return UpdatePlanner.forThisRuntime(profile, build);
    }

    @Bean
    RunningArtifact runningArtifact(DeploymentProfile profile, ReleaseBuild build, UpdateFiles files) {
        return RunningArtifact.of(profile, build, files);
    }

    @Bean
    InstallPreflight installPreflight(UpgradeBackups backups, InstanceStateRepository repository, UnitOfWork unitOfWork) {
        return new InstallPreflight(backups.directory(), backups::estimatedBytes, () -> unitOfWork.read(repository::find));
    }

    @Bean
    UpdateStager updateStager(DeploymentProfile profile, ReleaseBuild build, UpdateFiles files, ReleaseTrust trust,
                              ArtifactDownloader downloader, InstallPreflight preflight, UpdateProperties properties,
                              PanelActionAuditor auditor, InstanceContext instance, Clock clock) {
        UpdateAudit audit = (description, requestedBy) -> auditor.recordStaffAction(instance.instance(), requestedBy, description);
        return new UpdateStager(profile, build, files, trust, downloader, preflight, properties.backsUpBeforeUpdating(), audit, clock);
    }

    @Bean
    DefaultUpdateInstaller updateInstaller(DeploymentProfile profile, ConfigurableApplicationContext context, UpdateStager stager,
                                           MaintenanceOperations maintenance) {
        return new DefaultUpdateInstaller(updateHost(profile, context), stager, maintenance);
    }

    @Bean
    InstanceRestart instanceRestart(DeploymentProfile profile, ConfigurableApplicationContext context) {
        return switch (profile) {
            case DeploymentProfile.Embedded embedded -> {
                Runnable panelRestart = embedded.inputs().panelRestart();
                yield panelRestart != null ? new AutomaticRestart(Mode.IN_PLACE, panelRestart) : InstanceRestart.MANUAL;
            }
            case DeploymentProfile.SupervisedJar jar -> jar.launcher().can(Capability.RESTART)
                ? new AutomaticRestart(Mode.IN_PLACE, () -> UpdateRestart.restart(context))
                : InstanceRestart.MANUAL;
            case DeploymentProfile.Docker docker -> new AutomaticRestart(Mode.EXIT, () -> UpdateRestart.restart(context));
            case DeploymentProfile.Unmanaged unmanaged -> InstanceRestart.MANUAL;
        };
    }

    static Optional<UpdateHost> updateHost(DeploymentProfile profile, ConfigurableApplicationContext context) {
        return switch (profile) {
            case DeploymentProfile.Embedded embedded -> embeddedHost(embedded.inputs());
            case DeploymentProfile.SupervisedJar jar -> jar.launcher().can(Capability.UPDATE)
                ? Optional.of(new JarUpdateHost(() -> UpdateRestart.restartForUpdate(context)))
                : Optional.empty();
            case DeploymentProfile.Docker docker -> Optional.empty();
            case DeploymentProfile.Unmanaged unmanaged -> Optional.empty();
        };
    }

    private static Optional<UpdateHost> embeddedHost(EmbeddedHostContract.Inputs inputs) {
        Function<String, CompletionStage<Void>> prepare = inputs.updatePrepare();
        Runnable restart = inputs.updateRestart();
        return prepare != null && restart != null ? Optional.of(new EmbeddedHostBridge(prepare, restart)) : Optional.empty();
    }
}
