package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.host.HostLocks;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.state.UpdateFiles;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;

final class FolderClaim {
    private static final long NO_WAITING = 0;

    private final Path lockFile;
    private final PluginLogger logger;
    private HostLocks.@Nullable Hold hold;

    FolderClaim(UpdateFiles files, PluginLogger logger) {
        this.lockFile = files.pluginUpdateLock();
        this.logger = logger;
    }

    void take() throws SelfUpdateException {
        try {
            hold = HostLocks.hold(lockFile, NO_WAITING, () -> false);
        } catch (HostLocks.HoldRefusedException shared) {
            throw new SelfUpdateException(PluginUpdateProblem.OTHER, "another running server uses the same modl folder ("
                    + lockFile.getParent() + ")", shared);
        } catch (IOException unlockable) {
            logger.debug("modl could not lock " + lockFile + ": " + unlockable.getMessage());
        }
    }

    void release() {
        HostLocks.Hold held = hold;
        hold = null;
        if (held != null) held.close();
    }
}
