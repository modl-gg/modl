package gg.modl.update.state;

import gg.modl.update.version.ReleaseVersion;
import java.nio.file.Path;

public final class InstalledUpdateNotice {
    private InstalledUpdateNotice() {
    }

    public static String text(ReleaseVersion installed, ReleaseVersion started, Path committedFile) {
        return "modl " + installed + ", installed with Update now, runs in place of this modl " + started + ". To go back to " + started
            + ", stop modl and move " + committedFile + " away.";
    }
}
