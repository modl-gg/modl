package gg.modl.minecraft.core.selfupdate;

import gg.modl.proto.modl.v1.ServerUpdateProblem;
import gg.modl.proto.modl.v1.ServerUpdateReport;
import gg.modl.proto.modl.v1.ServerUpdateRequirement;
import gg.modl.proto.modl.v1.ServerUpdateStatus;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.UnmetRequirement;

final class ServerUpdateReports {
    private ServerUpdateReports() {
    }

    static ServerUpdateReport toProto(PluginUpdateReport report) {
        ServerUpdateReport.Builder proto = ServerUpdateReport.newBuilder()
                .setStatus(statusOf(report.status()))
                .setVersion(report.version().toString());
        PluginUpdateProblem problem = report.problem();
        if (problem != null) proto.setProblem(problemOf(problem));
        UnmetRequirement requirement = report.requirement();
        if (requirement != null) proto.setRequirement(requirementOf(requirement));
        return proto.build();
    }

    private static ServerUpdateRequirement requirementOf(UnmetRequirement requirement) {
        ServerUpdateRequirement.Builder proto = ServerUpdateRequirement.newBuilder()
                .setName(requirement.name())
                .setNeeded(requirement.needed());
        String installed = requirement.installed();
        if (installed != null) proto.setInstalled(installed);
        return proto.build();
    }

    static ServerUpdateStatus statusOf(PluginUpdateStatus status) {
        switch (status) {
            case CURRENT:
                return ServerUpdateStatus.SERVER_UPDATE_STATUS_CURRENT;
            case DOWNLOADING:
                return ServerUpdateStatus.SERVER_UPDATE_STATUS_DOWNLOADING;
            case READY:
                return ServerUpdateStatus.SERVER_UPDATE_STATUS_READY;
            case RESTART:
                return ServerUpdateStatus.SERVER_UPDATE_STATUS_RESTART;
            case BLOCKED:
                return ServerUpdateStatus.SERVER_UPDATE_STATUS_BLOCKED;
            case FAILED:
                return ServerUpdateStatus.SERVER_UPDATE_STATUS_FAILED;
            case OTHER:
                return ServerUpdateStatus.SERVER_UPDATE_STATUS_UNSPECIFIED;
        }
        throw new IllegalStateException("Unhandled status " + status);
    }

    static ServerUpdateProblem problemOf(PluginUpdateProblem problem) {
        switch (problem) {
            case TURNED_OFF:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_TURNED_OFF;
            case UNSIGNED_BUILD:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_UNSIGNED_BUILD;
            case DOWNLOAD_FAILED:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_DOWNLOAD_FAILED;
            case RELEASE_REJECTED:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_RELEASE_REJECTED;
            case UPGRADE_PATH:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_UPGRADE_PATH;
            case REQUIREMENT_UNMET:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_REQUIREMENT_UNMET;
            case REQUIREMENT_UNKNOWN:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_REQUIREMENT_UNKNOWN;
            case SERVER_UNSUPPORTED:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_SERVER_UNSUPPORTED;
            case DISK_FULL:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_DISK_FULL;
            case NOT_WRITABLE:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_NOT_WRITABLE;
            case JAR_NOT_FOUND:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_NOT_FOUND;
            case JAR_CHANGED:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_CHANGED;
            case JAR_LINKED:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_LINKED;
            case JAR_DUPLICATED:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_DUPLICATED;
            case JAR_LOCKED:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_LOCKED;
            case UPDATE_FOLDER_OFF:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_UPDATE_FOLDER_OFF;
            case JAR_PUT_BACK:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_JAR_PUT_BACK;
            case START_FAILED:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_START_FAILED;
            case WITHDRAWN:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_WITHDRAWN;
            case OTHER:
                return ServerUpdateProblem.SERVER_UPDATE_PROBLEM_UNSPECIFIED;
        }
        throw new IllegalStateException("Unhandled problem " + problem);
    }
}
