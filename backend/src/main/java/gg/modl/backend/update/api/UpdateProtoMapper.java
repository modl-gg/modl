package gg.modl.backend.update.api;

import gg.modl.backend.infrastructure.proto.ProtoMapperSupport;
import gg.modl.backend.update.api.UpdateStatus.OfferedUpdate;
import gg.modl.backend.update.check.CheckOutcome;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.install.InstallProblem;
import gg.modl.backend.update.install.InstallStage;
import gg.modl.update.plugin.UnmetRequirement;
import gg.modl.update.release.UpdateEligibility;
import gg.modl.proto.modl.v1.AvailableRelease;
import gg.modl.proto.modl.v1.DeploymentKind;
import gg.modl.proto.modl.v1.FailedUpdate;
import gg.modl.proto.modl.v1.InstallAvailability;
import gg.modl.proto.modl.v1.InstallFailure;
import gg.modl.proto.modl.v1.InstallPhase;
import gg.modl.proto.modl.v1.ServerRollout;
import gg.modl.proto.modl.v1.ServerRolloutPhase;
import gg.modl.proto.modl.v1.ServerUpdate;
import gg.modl.proto.modl.v1.UpdateCheckOutcome;
import gg.modl.proto.modl.v1.UpdateInstallState;
import gg.modl.proto.modl.v1.UpdateSettings;
import gg.modl.proto.modl.v1.UpdateStatusResponse;
import gg.modl.backend.network.ServerUpdateProtos;
import gg.modl.backend.server.connection.KnownServer;
import gg.modl.backend.update.install.UpdateRoute;
import gg.modl.backend.update.rollout.RolloutProgress;
import gg.modl.backend.update.state.StoredRollout;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.release.ReleaseManifest;
import gg.modl.update.version.ReleaseVersion;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

final class UpdateProtoMapper {
    private UpdateProtoMapper() {
    }

    static UpdateStatusResponse toResponse(UpdateStatus status) {
        UpdateStatusResponse.Builder response = UpdateStatusResponse.newBuilder()
            .setCurrentVersion(status.currentVersion().toString())
            .setDeployment(deployment(status.deployment()))
            .setDismissed(status.dismissed())
            .setSettings(UpdateSettings.newBuilder()
                .setChecksEnabled(status.checksEnabled())
                .setChecksManagedByConfig(status.checksManagedByConfig())
                .setIncludePrereleases(status.includePrereleases())
                .setAutomaticPatches(status.automaticPatches())
                .setAutomaticPatchesSupported(status.automaticPatchesSupported()))
            .setLastOutcome(outcome(status.lastOutcome()))
            .setInstall(install(status))
            .setIncompatibleServers(status.refusedServers())
            .setPreUpdateBackup(status.preUpdateBackup());
        if (status.release() != null) {
            response.setRelease(release(status.release()));
        }
        if (status.lastCheckedAt() != null) {
            response.setLastCheckedAt(ProtoMapperSupport.toTimestamp(status.lastCheckedAt().toEpochMilli()));
        }
        if (status.nextCheckAt() != null) {
            response.setNextCheckAt(ProtoMapperSupport.toTimestamp(status.nextCheckAt().toEpochMilli()));
        }
        if (status.lastFailure() != null) {
            response.setLastFailure(FailedUpdate.newBuilder()
                .setFromVersion(status.lastFailure().from().toString())
                .setToVersion(status.lastFailure().to().toString())
                .setFailedAt(ProtoMapperSupport.toTimestamp(status.lastFailure().failedAt().toEpochMilli()))
                .setDatabaseRestored(status.lastFailure().restored()));
        }
        status.servers().forEach(server -> response.addServers(server(server)));
        if (status.rollout() != null) {
            response.setRollout(rollout(status.rollout()));
        }
        return response.build();
    }

    private static ServerUpdate server(KnownServer server) {
        ServerUpdate.Builder proto = ServerUpdate.newBuilder()
            .setId(server.id())
            .setName(server.name())
            .setPlatform(server.platform())
            .setPluginVersion(server.pluginVersion())
            .setConnected(server.connected());
        PluginUpdateReport update = server.update();
        if (update != null) {
            proto.setUpdate(ServerUpdateProtos.report(update));
            UnmetRequirement unmet = update.requirement();
            if (unmet != null) {
                proto.setRequirementLabel(unmet.displayName());
            }
        }
        return proto.build();
    }

    private static ServerRollout rollout(RolloutProgress progress) {
        StoredRollout rollout = progress.rollout();
        return ServerRollout.newBuilder()
            .setVersion(rollout.version())
            .setPhase(rollout.restarting() ? ServerRolloutPhase.SERVER_ROLLOUT_PHASE_RESTARTING
                : ServerRolloutPhase.SERVER_ROLLOUT_PHASE_PREPARING)
            .setStartedAt(ProtoMapperSupport.toTimestamp(rollout.startedAt().toEpochMilli()))
            .setPanelReady(progress.panelReady())
            .setContinued(rollout.continued())
            .build();
    }

    private static AvailableRelease release(OfferedUpdate offered) {
        ReleaseManifest manifest = offered.release().manifest();
        UpdateEligibility availability = offered.availability();
        AvailableRelease.Builder release = AvailableRelease.newBuilder()
            .setVersion(manifest.version().toString())
            .setPrerelease(manifest.version().isPrerelease())
            .setCritical(manifest.critical())
            .setReleaseUrl(offered.releaseUrl())
            .setInstallAvailability(offered.route() == UpdateRoute.WITH_SERVERS
                ? InstallAvailability.INSTALL_AVAILABILITY_WITH_SERVERS : availability(availability.reason()))
            .setMinJava(manifest.minJava());
        Instant publishedAt = manifest.publishedAt();
        if (publishedAt != null) {
            release.setPublishedAt(ProtoMapperSupport.toTimestamp(publishedAt.toEpochMilli()));
        }
        ReleaseVersion minUpgradeFrom = manifest.minUpgradeFrom();
        if (minUpgradeFrom != null) {
            release.setMinUpgradeFrom(minUpgradeFrom.toString());
        }
        String imageReference = offered.imageReference();
        if (imageReference != null) {
            release.setImageReference(imageReference);
        }
        ReleaseVersion requiredVersion = availability.requiredVersion();
        if (requiredVersion != null) {
            release.setRequiredVersion(requiredVersion.toString());
        }
        return release.build();
    }

    private static UpdateInstallState install(UpdateStatus status) {
        UpdateInstallState.Builder install = UpdateInstallState.newBuilder()
            .setPhase(phase(status.install().stage()))
            .setFailure(failure(status.install().problem()))
            .setDownloadPercent(status.install().downloadPercent());
        if (status.install().targetVersion() != null) {
            install.setTargetVersion(status.install().targetVersion());
        }
        return install.build();
    }

    private static DeploymentKind deployment(DeploymentProfile deployment) {
        return switch (deployment) {
            case DeploymentProfile.SupervisedJar jar -> DeploymentKind.DEPLOYMENT_KIND_JAR;
            case DeploymentProfile.Embedded embedded -> DeploymentKind.DEPLOYMENT_KIND_EMBEDDED;
            case DeploymentProfile.Docker docker -> DeploymentKind.DEPLOYMENT_KIND_DOCKER;
            case DeploymentProfile.Unmanaged unmanaged -> DeploymentKind.DEPLOYMENT_KIND_UNMANAGED;
        };
    }

    private static UpdateCheckOutcome outcome(@Nullable CheckOutcome outcome) {
        if (outcome == null) {
            return UpdateCheckOutcome.UPDATE_CHECK_OUTCOME_UNSPECIFIED;
        }
        return switch (outcome) {
            case SUCCEEDED -> UpdateCheckOutcome.UPDATE_CHECK_OUTCOME_SUCCEEDED;
            case NO_RELEASE -> UpdateCheckOutcome.UPDATE_CHECK_OUTCOME_NO_RELEASE;
            case NETWORK_ERROR -> UpdateCheckOutcome.UPDATE_CHECK_OUTCOME_NETWORK_ERROR;
            case RATE_LIMITED -> UpdateCheckOutcome.UPDATE_CHECK_OUTCOME_RATE_LIMITED;
            case INVALID_SIGNATURE -> UpdateCheckOutcome.UPDATE_CHECK_OUTCOME_INVALID_SIGNATURE;
            case INVALID_MANIFEST -> UpdateCheckOutcome.UPDATE_CHECK_OUTCOME_INVALID_MANIFEST;
            case UNSUPPORTED_FORMAT -> UpdateCheckOutcome.UPDATE_CHECK_OUTCOME_UNSUPPORTED_FORMAT;
        };
    }

    private static InstallAvailability availability(UpdateEligibility.Reason reason) {
        return switch (reason) {
            case AVAILABLE -> InstallAvailability.INSTALL_AVAILABILITY_AVAILABLE;
            case DOCKER_PULL -> InstallAvailability.INSTALL_AVAILABILITY_DOCKER;
            case UNMANAGED -> InstallAvailability.INSTALL_AVAILABILITY_UNMANAGED;
            case PLUGIN_JAR_REQUIRED -> InstallAvailability.INSTALL_AVAILABILITY_PLUGIN_JAR_REQUIRED;
            case UPGRADE_PATH_UNSUPPORTED -> InstallAvailability.INSTALL_AVAILABILITY_UPGRADE_PATH_UNSUPPORTED;
            case JAVA_TOO_OLD -> InstallAvailability.INSTALL_AVAILABILITY_JAVA_TOO_OLD;
            case LAUNCHER_TOO_OLD -> InstallAvailability.INSTALL_AVAILABILITY_LAUNCHER_TOO_OLD;
            case HOST_TOO_OLD -> InstallAvailability.INSTALL_AVAILABILITY_HOST_TOO_OLD;
            case ARTIFACT_MISSING -> InstallAvailability.INSTALL_AVAILABILITY_ARTIFACT_MISSING;
            case SIGNING_KEY_UNKNOWN_TO_HOST -> InstallAvailability.INSTALL_AVAILABILITY_SIGNING_KEY_UNKNOWN_TO_HOST;
            case REQUIREMENT_UNKNOWN -> InstallAvailability.INSTALL_AVAILABILITY_REQUIREMENT_UNKNOWN;
        };
    }

    private static InstallPhase phase(InstallStage stage) {
        return switch (stage) {
            case IDLE -> InstallPhase.INSTALL_PHASE_IDLE;
            case DOWNLOADING -> InstallPhase.INSTALL_PHASE_DOWNLOADING;
            case PREPARING -> InstallPhase.INSTALL_PHASE_PREPARING;
            case RESTARTING -> InstallPhase.INSTALL_PHASE_RESTARTING;
            case FAILED -> InstallPhase.INSTALL_PHASE_FAILED;
        };
    }

    private static InstallFailure failure(@Nullable InstallProblem problem) {
        if (problem == null) {
            return InstallFailure.INSTALL_FAILURE_UNSPECIFIED;
        }
        return switch (problem) {
            case DOWNLOAD -> InstallFailure.INSTALL_FAILURE_DOWNLOAD;
            case VERIFICATION -> InstallFailure.INSTALL_FAILURE_VERIFICATION;
            case DISK_SPACE -> InstallFailure.INSTALL_FAILURE_DISK_SPACE;
            case BACKUP_DIRECTORY -> InstallFailure.INSTALL_FAILURE_BACKUP_DIRECTORY;
            case DATABASE -> InstallFailure.INSTALL_FAILURE_DATABASE;
            case PREPARATION -> InstallFailure.INSTALL_FAILURE_PREPARATION;
            case INTERNAL -> InstallFailure.INSTALL_FAILURE_INTERNAL;
        };
    }
}
