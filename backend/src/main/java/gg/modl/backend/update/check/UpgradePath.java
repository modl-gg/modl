package gg.modl.backend.update.check;

import gg.modl.update.ReleaseVersion;
import gg.modl.update.SignedRelease;

public final class UpgradePath {
    private UpgradePath() {
    }

    public static boolean blocks(ReleaseVersion running, SignedRelease release) {
        return running.isOlderThan(release.manifest().minUpgradeFrom());
    }

    public static String installFirst(SignedRelease release) {
        return "Install modl " + release.manifest().minUpgradeFrom() + " first, start it once, then this version.";
    }
}
