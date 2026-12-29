package gg.modl.backend.update.rollout;

import gg.modl.backend.server.connection.KnownServer;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.version.ReleaseVersion;
import java.util.List;

record RolloutReadiness(ReleaseVersion target, List<KnownServer> servers) {
    List<KnownServer> waitingFor() {
        return servers.stream().filter(server -> !isPrepared(server)).toList();
    }

    boolean everyServerIsPrepared() {
        return waitingFor().isEmpty();
    }

    boolean panelHostIsPrepared() {
        return servers.stream().anyMatch(server -> server.hostsThePanel() && isPrepared(server));
    }

    boolean panelHostFailed() {
        return servers.stream().anyMatch(server -> server.hostsThePanel() && server.update() != null
            && server.update().status() == PluginUpdateStatus.FAILED && server.update().version().equals(target));
    }

    boolean knowsNoServer() {
        return servers.isEmpty();
    }

    boolean aCoreWaitsForThePanel() {
        return servers.stream().anyMatch(server -> server.isCore() && waitsForThePanel(server));
    }

    boolean onlyMembersAreLeftAndOneWaitsForThePanel() {
        return servers.stream().noneMatch(KnownServer::isCore) && servers.stream().anyMatch(this::waitsForThePanel);
    }

    boolean onlyServersLeftOutHoldThePanel() {
        return servers.stream().filter(KnownServer::isCore).noneMatch(this::mayStillCome)
            && (servers.stream().anyMatch(this::waitsForThePanel) || servers.stream().noneMatch(this::mayStillCome));
    }

    private boolean mayStillCome(KnownServer server) {
        return !server.connected() || isPrepared(server);
    }

    private boolean waitsForThePanel(KnownServer server) {
        return server.contact() == KnownServer.Contact.REFUSED && runsTheTarget(server);
    }

    private boolean isPrepared(KnownServer server) {
        PluginUpdateReport report = server.update();
        return runsTheTarget(server) || (report != null && report.status().prepared() && report.version().equals(target));
    }

    private boolean runsTheTarget(KnownServer server) {
        ReleaseVersion running = ReleaseVersion.tryParse(server.pluginVersion());
        return running != null && running.compatibleWith(target);
    }
}
