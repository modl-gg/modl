package gg.modl.update.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.version.CompatibilityHeaders;
import gg.modl.update.version.ReleaseVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PluginUpdateHeadersTest {
    private static final ReleaseVersion VERSION = ReleaseVersion.parse("3.1.0-rc.1");

    @Test
    void aTargetSurvivesItsHeader() {
        PluginUpdateTarget target = new PluginUpdateTarget(VERSION, false, 12);

        assertEquals(target, PluginUpdateTarget.fromHeaders(target.toHeader(), "3.0.0"));
    }

    @Test
    void aServerWithoutATargetHeaderIsFollowedByItsVersion() {
        assertEquals(new PluginUpdateTarget(VERSION, true, 0), PluginUpdateTarget.fromHeaders(null, "3.1.0-rc.1"));
        assertNull(PluginUpdateTarget.fromHeaders(null, null));
        assertNull(PluginUpdateTarget.fromHeaders(null, "modl"));
    }

    @Test
    void reportsSurviveTheirHeader() {
        assertRoundTrip(PluginUpdateReport.of(PluginUpdateStatus.READY, VERSION));
        assertRoundTrip(PluginUpdateReport.failed(VERSION, PluginUpdateProblem.START_FAILED));
        assertRoundTrip(PluginUpdateReport.blocked(VERSION, new UnmetRequirement("java", "21", "17")));
        assertRoundTrip(PluginUpdateReport.blocked(VERSION, new UnmetRequirement("packetevents", ">2.15.1", null)));
    }

    @Test
    void theLongestReportFitsItsHeader() {
        StringBuilder text = new StringBuilder();
        while (text.length() < 100) {
            text.append('9');
        }
        PluginUpdateReport longest = PluginUpdateReport.blocked(ReleaseVersion.parse("999999999.999999999.999999999-" + text.substring(0, 32)),
            new UnmetRequirement(text.toString(), text.toString(), text.toString()));

        assertTrue(longest.toHeader().length() <= CompatibilityHeaders.MAX_PLUGIN_UPDATE_LENGTH);
        assertNotNull(PluginUpdateReport.fromHeader(longest.toHeader()));
    }

    @Test
    void laterValuesAndFieldsAreTolerated() {
        PluginUpdateReport report = PluginUpdateReport.fromHeader("status=POLISHING;version=3.1.0;problem=TOO_SHINY;mood=good");

        assertNotNull(report);
        assertEquals(PluginUpdateStatus.OTHER, report.status());
        assertEquals(PluginUpdateProblem.OTHER, report.problem());
    }

    @Test
    void installedVersionsWithOddCharactersCannotBreakTheHeader() {
        PluginUpdateReport report = PluginUpdateReport.blocked(VERSION, new UnmetRequirement("java", "21", "17;status=READY\r\nX: 1"));

        PluginUpdateReport read = PluginUpdateReport.fromHeader(report.toHeader());

        assertNotNull(read);
        assertEquals(PluginUpdateStatus.BLOCKED, read.status());
        assertEquals("17_status_READY__X__1", read.requirement().installed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "READY", "status=READY", "status=READY;version=latest", "status=READY;status=READY;version=3.1.0",
        "status=READY;version=3.1.0;problem=<b>", "status=READY;version=3.1.0;"})
    void malformedReportsAreIgnored(String header) {
        assertNull(PluginUpdateReport.fromHeader(header));
    }

    private static void assertRoundTrip(PluginUpdateReport report) {
        assertEquals(report, PluginUpdateReport.fromHeader(report.toHeader()));
    }
}
