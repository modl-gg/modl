package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.realtime.ConnectionListener;
import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.realtime.TerminationReason;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.ServerUpdateTarget;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.version.ReleaseVersion;

public final class SelfUpdateChannel {
    private SelfUpdateChannel() {
    }

    public static Runnable attach(UpdateExchange updates, RealtimeConnection connection) {
        connection.register(PayloadCase.SERVER_UPDATE_TARGET, envelope -> receive(updates, envelope.getServerUpdateTarget()));
        connection.addListener(new LinkState(updates, connection));
        return updates.onReportChanged(() -> report(updates, connection));
    }

    private static void receive(UpdateExchange updates, ServerUpdateTarget target) {
        ReleaseVersion version = ReleaseVersion.tryParse(target.getVersion());
        if (version != null && target.getAttempt() >= 0) {
            updates.pushed(new PluginUpdateTarget(version, target.getInstall(), target.getAttempt()));
        }
    }

    private static void report(UpdateExchange updates, RealtimeConnection connection) {
        if (!connection.isConnected()) return;
        connection.send(RealtimeEnvelope.newBuilder()
                .setServerUpdateReport(ServerUpdateReports.toProto(updates.report()))
                .build());
    }

    private static final class LinkState implements ConnectionListener {
        private final UpdateExchange updates;
        private final RealtimeConnection connection;

        private LinkState(UpdateExchange updates, RealtimeConnection connection) {
            this.updates = updates;
            this.connection = connection;
        }

        @Override
        public void onConnected(boolean first) {
            report(updates, connection);
        }

        @Override
        public void onDisconnected() {
            updates.linkLost();
        }

        @Override
        public void onReplaced() {
            updates.linkLost();
        }

        @Override
        public void onTerminated(TerminationReason reason) {
            updates.linkLost();
        }
    }
}
