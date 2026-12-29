package gg.modl.update.release;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gg.modl.update.version.ReleaseVersion;
import org.junit.jupiter.api.Test;

class ReleaseLayoutTest {
    private static final ReleaseVersion VERSION = ReleaseVersion.parse("3.0.1");

    @Test
    void theAddressesFollowTheLayoutOfGitHubReleases() {
        for (String base : new String[] {"https://mirror.example/releases", "https://mirror.example/releases/"}) {
            ReleaseLayout layout = new ReleaseLayout(base);

            assertEquals("https://mirror.example/releases/latest/download/modl-release.json", layout.latestReleaseFile());
            assertEquals("https://mirror.example/releases/download/v3.0.1/modl-release.json", layout.releaseFile(VERSION));
            assertEquals("https://mirror.example/releases/download/v3.0.1/modl-server-3.0.1.jar", layout.file(VERSION, "modl-server-3.0.1.jar"));
        }
    }
}
