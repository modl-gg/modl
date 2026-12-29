package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateNoticeTest {
    private static final String RELEASE_PAGE = "https://mirror.example.com/modl/releases/tag/v3.0.2";

    private final RecordingPluginLogger logger = new RecordingPluginLogger();

    private static final String THIS_PLUGIN = "3.0.1";

    @Test
    void theNoticeNamesTheReleasePageTheServerSent() {
        notice().announceOnce(startup("3.0.2", RELEASE_PAGE), true, false);

        assertEquals(2, logger.warnings().size(), logger.warnings().toString());
        assertEquals("modl 3.0.2 is available (this plugin is 3.0.1).", logger.warnings().get(0));
        assertTrue(logger.warnings().get(1).endsWith(RELEASE_PAGE), logger.warnings().toString());
    }

    @Test
    void aServerThatSendsNoReleaseLeavesTheConsoleQuiet() {
        notice().announceOnce(startup(null, null), true, false);

        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void aReleaseThisPluginAlreadyRunsIsNotAnnounced() {
        notice().announceOnce(startup(THIS_PLUGIN, RELEASE_PAGE), true, false);

        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void aReleaseOlderThanThisPluginIsNotAnnounced() {
        notice().announceOnce(startup("3.0.0", RELEASE_PAGE), true, false);

        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void controlCharactersFromTheServerNeverReachTheConsole() {
        notice().announceOnce(startup("3.0.2\n\u001b[31mfake", "https://x.example/\n\u001b[0m"), true, false);
        notice().announceOnce(startup("3.0.2", "https://x.example/\u001b[0m"), true, false);

        assertEquals(1, logger.warnings().size(), logger.warnings().toString());
        assertTrue(logger.warnings().get(0).startsWith("modl 3.0.2 is available"), logger.warnings().toString());
    }

    @Test
    void aVersionThePanelAlreadyRunsIsLeftToThePluginsOwnUpdate() {
        StartupResponse panelAhead = startup("3.0.2", "3.0.2", RELEASE_PAGE);

        notice().announceOnce(panelAhead, true, true);
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());

        notice().announceOnce(panelAhead, true, false);
        assertEquals("modl 3.0.2 is available (this plugin is 3.0.1).", logger.warnings().get(0));
    }

    private UpdateNotice notice() {
        return new UpdateNotice(logger, THIS_PLUGIN);
    }

    private static StartupResponse startup(String latestVersion, String releasePage) {
        return startup("3.0.1", latestVersion, releasePage);
    }

    private static StartupResponse startup(String panelVersion, String latestVersion, String releasePage) {
        return new StartupResponse("https://panel.example.com", null, "srv", false, 1, Collections.<String>emptyList(), false,
                panelVersion, latestVersion, releasePage);
    }
}
