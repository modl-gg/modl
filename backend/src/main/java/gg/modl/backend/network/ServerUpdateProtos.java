package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ServerUpdateProblem;
import gg.modl.proto.modl.v1.ServerUpdateReport;
import gg.modl.proto.modl.v1.ServerUpdateRequirement;
import gg.modl.proto.modl.v1.ServerUpdateStatus;
import gg.modl.proto.modl.v1.ServerUpdateTarget;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.plugin.UnmetRequirement;
import gg.modl.update.version.ReleaseVersion;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class ServerUpdateProtos {
    private ServerUpdateProtos() {
    }

    static ServerUpdateTarget target(PluginUpdateTarget target) {
        return ServerUpdateTarget.newBuilder()
            .setVersion(target.version().toString())
            .setInstall(target.install())
            .setAttempt(target.attempt())
            .build();
    }

    static Optional<PluginUpdateReport> reported(ServerUpdateReport reported) {
        ReleaseVersion version = ReleaseVersion.tryParse(reported.getVersion());
        if (version == null) {
            return Optional.empty();
        }
        PluginUpdateReport named = new PluginUpdateReport(status(reported.getStatus()), version,
            reported.hasProblem() ? problem(reported.getProblem()) : null,
            reported.hasRequirement() ? requirement(reported.getRequirement()) : null);
        return Optional.ofNullable(PluginUpdateReport.fromHeader(named.toHeader()));
    }

    public static ServerUpdateReport report(PluginUpdateReport report) {
        ServerUpdateReport.Builder proto = ServerUpdateReport.newBuilder()
            .setStatus(status(report.status()))
            .setVersion(report.version().toString());
        PluginUpdateProblem problem = report.problem();
        if (problem != null) {
            proto.setProblem(problem(problem));
        }
        UnmetRequirement unmet = report.requirement();
        if (unmet != null) {
            ServerUpdateRequirement.Builder requirement = ServerUpdateRequirement.newBuilder()
                .setName(unmet.name())
                .setNeeded(unmet.needed());
            String installed = unmet.installed();
            if (installed != null) {
                requirement.setInstalled(installed);
            }
            proto.setRequirement(requirement);
        }
        return proto.build();
    }

    private static UnmetRequirement requirement(ServerUpdateRequirement requirement) {
        return new UnmetRequirement(requirement.getName(), requirement.getNeeded(),
            requirement.hasInstalled() ? requirement.getInstalled() : null);
    }

    private static PluginUpdateStatus status(ServerUpdateStatus status) {
        return switch (status) {
            case SERVER_UPDATE_STATUS_CURRENT -> PluginUpdateStatus.CURRENT;
            case SERVER_UPDATE_STATUS_DOWNLOADING -> PluginUpdateStatus.DOWNLOADING;
            case SERVER_UPDATE_STATUS_READY -> PluginUpdateStatus.READY;
            case SERVER_UPDATE_STATUS_RESTART -> PluginUpdateStatus.RESTART;
            case SERVER_UPDATE_STATUS_BLOCKED -> PluginUpdateStatus.BLOCKED;
            case SERVER_UPDATE_STATUS_FAILED -> PluginUpdateStatus.FAILED;
            case SERVER_UPDATE_STATUS_UNSPECIFIED, UNRECOGNIZED -> PluginUpdateStatus.OTHER;
        };
    }

    private static ServerUpdateStatus status(PluginUpdateStatus status) {
        return switch (status) {
            case CURRENT -> ServerUpdateStatus.SERVER_UPDATE_STATUS_CURRENT;
            case DOWNLOADING -> ServerUpdateStatus.SERVER_UPDATE_STATUS_DOWNLOADING;
            case READY -> ServerUpdateStatus.SERVER_UPDATE_STATUS_READY;
            case RESTART -> ServerUpdateStatus.SERVER_UPDATE_STATUS_RESTART;
            case BLOCKED -> ServerUpdateStatus.SERVER_UPDATE_STATUS_BLOCKED;
            case FAILED -> ServerUpdateStatus.SERVER_UPDATE_STATUS_FAILED;
            case OTHER -> ServerUpdateStatus.SERVER_UPDATE_STATUS_UNSPECIFIED;
        };
    }

    private static PluginUpdateProblem problem(ServerUpdateProblem problem) {
        return switch (problem) {
            case SERVER_UPDATE_PROBLEM_TURNED_OFF -> PluginUpdateProblem.TURNED_OFF;
            case SERVER_UPDATE_PROBLEM_UNSIGNED_BUILD -> PluginUpdateProblem.UNSIGNED_BUILD;
            case SERVER_UPDATE_PROBLEM_DOWNLOAD_FAILED -> PluginUpdateProblem.DOWNLOAD_FAILED;
            case SERVER_UPDATE_PROBLEM_RELEASE_REJECTED -> PluginUpdateProblem.RELEASE_REJECTED;
            case SERVER_UPDATE_PROBLEM_UPGRADE_PATH -> PluginUpdateProblem.UPGRADE_PATH;
            case SERVER_UPDATE_PROBLEM_REQUIREMENT_UNMET -> PluginUpdateProblem.REQUIREMENT_UNMET;
            case SERVER_UPDATE_PROBLEM_REQUIREMENT_UNKNOWN -> PluginUpdateProblem.REQUIREMENT_UNKNOWN;
            case SERVER_UPDATE_PROBLEM_SERVER_UNSUPPORTED -> PluginUpdateProblem.SERVER_UNSUPPORTED;
            case SERVER_UPDATE_PROBLEM_DISK_FULL -> PluginUpdateProblem.DISK_FULL;
            case SERVER_UPDATE_PROBLEM_NOT_WRITABLE -> PluginUpdateProblem.NOT_WRITABLE;
            case SERVER_UPDATE_PROBLEM_JAR_NOT_FOUND -> PluginUpdateProblem.JAR_NOT_FOUND;
            case SERVER_UPDATE_PROBLEM_JAR_CHANGED -> PluginUpdateProblem.JAR_CHANGED;
            case SERVER_UPDATE_PROBLEM_JAR_LINKED -> PluginUpdateProblem.JAR_LINKED;
            case SERVER_UPDATE_PROBLEM_JAR_DUPLICATED -> PluginUpdateProblem.JAR_DUPLICATED;
            case SERVER_UPDATE_PROBLEM_JAR_LOCKED -> PluginUpdateProblem.JAR_LOCKED;
            case SERVER_UPDATE_PROBLEM_UPDATE_FOLDER_OFF -> PluginUpdateProblem.UPDATE_FOLDER_OFF;
            case SERVER_UPDATE_PROBLEM_JAR_PUT_BACK -> PluginUpdateProblem.JAR_PUT_BACK;
            case SERVER_UPDATE_PROBLEM_START_FAILED -> PluginUpdateProblem.START_FAILED;
            case SERVER_UPDATE_PROBLEM_WITHDRAWN -> PluginUpdateProblem.WITHDRAWN;
            case SERVER_UPDATE_PROBLEM_UNSPECIFIED, UNRECOGNIZED -> PluginUpdateProblem.OTHER;
        };
    }

    private static ServerUpdateProblem problem(PluginUpdateProblem problem) {
        return switch (problem) {
            case TURNED_OFF -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_TURNED_OFF;
            case UNSIGNED_BUILD -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_UNSIGNED_BUILD;
            case DOWNLOAD_FAILED -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_DOWNLOAD_FAILED;
            case RELEASE_REJECTED -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_RELEASE_REJECTED;
            case UPGRADE_PATH -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_UPGRADE_PATH;
            case REQUIREMENT_UNMET -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_REQUIREMENT_UNMET;
            case REQUIREMENT_UNKNOWN -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_REQUIREMENT_UNKNOWN;
            case SERVER_UNSUPPORTED -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_SERVER_UNSUPPORTED;
            case DISK_FULL -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_DISK_FULL;
            case NOT_WRITABLE -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_NOT_WRITABLE;
            case JAR_NOT_FOUND -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_NOT_FOUND;
            case JAR_CHANGED -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_CHANGED;
            case JAR_LINKED -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_LINKED;
            case JAR_DUPLICATED -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_DUPLICATED;
            case JAR_LOCKED -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_LOCKED;
            case UPDATE_FOLDER_OFF -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_UPDATE_FOLDER_OFF;
            case JAR_PUT_BACK -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_PUT_BACK;
            case START_FAILED -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_START_FAILED;
            case WITHDRAWN -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_WITHDRAWN;
            case OTHER -> ServerUpdateProblem.SERVER_UPDATE_PROBLEM_UNSPECIFIED;
        };
    }
}
