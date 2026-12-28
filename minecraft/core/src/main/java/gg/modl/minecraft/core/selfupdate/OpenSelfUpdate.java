package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.PluginUpdateFiles;
import gg.modl.update.ReleaseVersion;
import gg.modl.update.UpdateFiles;
import gg.modl.update.UpdateStateException;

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
