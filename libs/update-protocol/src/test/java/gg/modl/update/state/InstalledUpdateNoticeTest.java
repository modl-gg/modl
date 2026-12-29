package gg.modl.update.state;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gg.modl.update.version.ReleaseVersion;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;

class InstalledUpdateNoticeTest {
    @Test
    void theNoticeNamesBothVersionsAndTheFileToMoveAway() {
        assertEquals("modl 3.0.2, installed with Update now, runs in place of this modl 3.0.1. "
                + "To go back to 3.0.1, stop modl and move " + Paths.get("updates", "committed.json") + " away.",
            InstalledUpdateNotice.text(ReleaseVersion.parse("3.0.2"), ReleaseVersion.parse("3.0.1"), Paths.get("updates", "committed.json")));
    }
}
