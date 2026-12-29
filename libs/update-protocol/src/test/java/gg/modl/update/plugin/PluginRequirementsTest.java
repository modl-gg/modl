package gg.modl.update.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import gg.modl.update.SurfaceFixtures;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PluginRequirementsTest {
    private static final PluginRequirements FIXTURE =
        PluginRequirements.parse(String.join("\n", SurfaceFixtures.lines(SurfaceFixtures.PLUGIN_REQUIREMENTS)));

    @Test
    void theFormatMatchesItsFrozenFixture() {
        assertEquals(SurfaceFixtures.pluginRequirements(), SurfaceFixtures.lines(SurfaceFixtures.PLUGIN_REQUIREMENTS));
    }

    @Test
    void aServerWithEverythingItNeedsPasses() {
        assertVerdict(PluginRequirements.Verdict.MET, FIXTURE.check("SPIGOT", installed("java", "8", "packetevents", "2.15.1")));
        assertVerdict(PluginRequirements.Verdict.MET, FIXTURE.check("SPIGOT", installed("java", "21", "packetevents", "2.16.0-SNAPSHOT")));
    }

    @Test
    void whatIsMissingOrTooOldIsNamed() {
        assertEquals(new UnmetRequirement("packetevents", "2.15.1", "2.14.0"),
            FIXTURE.check("SPIGOT", installed("java", "8", "packetevents", "2.14.0")).requirement().orElse(null));
        assertEquals(new UnmetRequirement("packetevents", "2.15.1", null),
            FIXTURE.check("SPIGOT", installed("java", "8", "packetevents", null)).requirement().orElse(null));
    }

    @Test
    void aBrokenRangeStopsOnlyTheVersionsInIt() {
        assertEquals(new UnmetRequirement("packetevents", ">2.15.1", "2.15.1"),
            FIXTURE.check("FABRIC/1.21.1", installed("fabricloader", "0.20.1", "packetevents", "2.15.1")).requirement().orElse(null));
        assertVerdict(PluginRequirements.Verdict.MET,
            FIXTURE.check("FABRIC/1.21.1", installed("fabricloader", "0.20.1", "packetevents", "2.15.2")));
        assertVerdict(PluginRequirements.Verdict.MET,
            FIXTURE.check("FABRIC/1.21.1", installed("fabricloader", "0.20.1", "packetevents", null)));
    }

    @Test
    void aServerTheReleaseDoesNotListIsUnsupported() {
        assertVerdict(PluginRequirements.Verdict.UNSUPPORTED, FIXTURE.check("FABRIC/1.20.1", installed("java", "17")));
    }

    @Test
    void whatThisVersionCannotCheckIsUnknown() {
        assertVerdict(PluginRequirements.Verdict.UNKNOWN, FIXTURE.check("SPIGOT", installed("java", "21")));
        assertUnknown("modl-plugin-requirements 2\nneeds SPIGOT java 8");
        assertUnknown("modl-plugin-requirements 1\nneeds SPIGOT java 8\nforbids SPIGOT java 9");
        assertUnknown("modl-plugin-requirements 1");
        assertUnknown("");
    }

    @Test
    void versionsAreComparedByTheirNumbers() {
        assertEquals(-1, NumericVersion.compare("26.4.0.34-beta", "26.4.0.34"));
        assertEquals(0, NumericVersion.compare("26.4.0.34-beta", "26.4.0.34-beta"));
        assertEquals(1, NumericVersion.compare("26.4.0.35-beta", "26.4.0.34"));
        assertEquals(1, NumericVersion.compare("0.92.13+1.20.1", "0.92.9+1.20.1"));
        assertEquals(-1, NumericVersion.compare("21.1", "21.1.268"));
        assertFalse(NumericVersion.compare("unknown", "1") >= 0);
        assertFalse(NumericVersion.compare("99999999999999999999", "1") >= 0);
    }

    private static void assertUnknown(String text) {
        assertVerdict(PluginRequirements.Verdict.UNKNOWN, PluginRequirements.parse(text).check("SPIGOT", installed("java", "21")));
    }

    private static void assertVerdict(PluginRequirements.Verdict expected, PluginRequirements.Check check) {
        assertEquals(expected, check.verdict());
    }

    private static Map<String, String> installed(String... pairs) {
        Map<String, String> installed = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            installed.put(pairs[i], pairs[i + 1]);
        }
        return installed;
    }
}
