package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.CommittedUpdate;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.TransactionKind;
import gg.modl.update.UpdateFiles;
import gg.modl.update.UpdateState;
import gg.modl.update.UpdateStateException;
import gg.modl.update.UpdateTransaction;

final class WayBack {
    private final UpdateFiles panel;
    private final PluginLogger logger;

    WayBack(UpdateFiles panel, PluginLogger logger) {
        this.panel = panel;
        this.logger = logger;
    }

    boolean leadsFrom(ReleaseVersion current, ReleaseVersion previous) {
        UpdateState state;
        try {
            state = panel.readState();
        } catch (UpdateStateException unreadable) {
            logger.debug("modl stays on " + current + " because the panel's update state is unreadable: " + unreadable.getMessage());
            return false;
        }
        UpdateTransaction pending = state.pending();
        if (pending != null) return pending.rollbackAllowed() && previous.compatibleWith(pending.from());
        CommittedUpdate committed = state.committed();
        if (committed == null || !committed.version().equals(current)) return true;
        return committed.kind() == TransactionKind.EMBEDDED && previous.compatibleWith(current);
    }
}
