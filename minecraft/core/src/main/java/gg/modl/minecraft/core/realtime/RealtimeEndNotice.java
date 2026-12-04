package gg.modl.minecraft.core.realtime;

import gg.modl.minecraft.core.util.PluginLogger;

public final class RealtimeEndNotice implements ConnectionListener {
    private final PluginLogger logger;

    public RealtimeEndNotice(PluginLogger logger) {
        this.logger = logger;
    }

    static String notice(TerminationReason reason) {
        return "[Realtime] The modl server ended live updates (" + reason.description()
            + "); this server falls back to periodic sync until the plugin restarts.";
    }

    @Override
    public void onConnected(boolean first) {
    }

    @Override
    public void onDisconnected() {
    }

    @Override
    public void onResyncAdvised() {
    }

    @Override
    public void onReplaced() {
    }

    @Override
    public void onTerminated(TerminationReason reason) {
        if (reason == TerminationReason.CREDENTIALS_REJECTED) return;
        logger.warning(notice(reason));
    }
}
