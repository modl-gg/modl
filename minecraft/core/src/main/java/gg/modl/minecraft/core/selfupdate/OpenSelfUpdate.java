package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.state.PluginUpdateFiles;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.version.ReleaseVersion;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Set;

public final class OpenSelfUpdate {
    private OpenSelfUpdate() {
    }

    public static Set<ReleaseVersion> versionsIn(Path dataFolder) {
        try {
            return new PluginUpdateFiles(new UpdateFiles(dataFolder)).read().versionsInUse();
        } catch (UpdateStateException damaged) {
            return Collections.emptySet();
        }
    }
}
