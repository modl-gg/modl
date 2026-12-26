package gg.modl.minecraft.core.packet;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketInterceptionPolicyTest {
    private static ProxyPluginRegistry registryOf(String... pluginIds) {
        Set<String> present = new HashSet<>(Arrays.asList(pluginIds));
        return pluginId -> present.contains(pluginId) ? PacketEventsVersion.MINIMUM : null;
    }

    private static ProxyPluginRegistry withPacketEvents(String... pluginIds) {
        String[] withPacketEvents = Arrays.copyOf(pluginIds, pluginIds.length + 1);
        withPacketEvents[pluginIds.length] = PacketInterceptionPolicy.PACKETEVENTS_PLUGIN_ID;
        return registryOf(withPacketEvents);
    }

    @Test
    void autoEnablesOnAProxyWithoutPacketRewritingPlugins() {
        PacketInterceptionDecision decision =
                PacketInterceptionPolicy.decide(PacketInterceptionMode.AUTO, withPacketEvents("luckperms"));

        assertTrue(decision.isEnabled());
    }

    @Test
    void interceptionIsOffWhenPacketEventsIsNotInstalled() {
        PacketInterceptionDecision decision =
                PacketInterceptionPolicy.decide(PacketInterceptionMode.AUTO, registryOf("luckperms"));

        assertFalse(decision.isEnabled());
        assertTrue(decision.getReason().startsWith("PacketEvents is not installed on this proxy"));
    }

    @Test
    void anOutdatedPacketEventsTurnsInterceptionOff() {
        PacketInterceptionDecision decision = PacketInterceptionPolicy.decide(PacketInterceptionMode.ENABLED,
                pluginId -> PacketInterceptionPolicy.PACKETEVENTS_PLUGIN_ID.equals(pluginId) ? "2.7.0" : null);

        assertFalse(decision.isEnabled());
        assertTrue(decision.getReason().contains("2.15.1"));
    }

    @Test
    void enabledCannotOverrideAMissingPacketEvents() {
        PacketInterceptionDecision decision =
                PacketInterceptionPolicy.decide(PacketInterceptionMode.ENABLED, registryOf());

        assertFalse(decision.isEnabled());
    }

    @Test
    void missingPacketEventsIsReportedAsInformation() {
        RecordingPluginLogger logger = new RecordingPluginLogger();

        PacketInterceptionPolicy.decide(PacketInterceptionMode.AUTO, registryOf()).report(logger);

        assertEquals(1, logger.infos().size());
        assertTrue(logger.warnings().isEmpty());
    }

    @Test
    void autoDisablesWhenLimboApiIsInstalled() {
        PacketInterceptionDecision decision =
                PacketInterceptionPolicy.decide(PacketInterceptionMode.AUTO, withPacketEvents("limboapi"));

        assertFalse(decision.isEnabled());
        assertTrue(decision.getReason().startsWith("packet rewriting by LimboAPI is incompatible"), decision.getReason());
        assertTrue(decision.getReason().contains(PacketInterceptionPolicy.CONFIG_KEY));
    }

    @Test
    void conflictsAreReportedAsWarnings() {
        RecordingPluginLogger logger = new RecordingPluginLogger();

        PacketInterceptionPolicy.decide(PacketInterceptionMode.AUTO, withPacketEvents("limboapi")).report(logger);

        assertEquals(1, logger.warnings().size());
        assertTrue(logger.infos().isEmpty());
    }

    @Test
    void autoNamesEveryDetectedConflict() {
        PacketInterceptionDecision decision = PacketInterceptionPolicy.decide(
                PacketInterceptionMode.AUTO, withPacketEvents("limboapi", "eaglerxserver"));

        assertFalse(decision.isEnabled());
        assertTrue(decision.getReason().startsWith("packet rewriting by LimboAPI and EaglerXServer is incompatible"), decision.getReason());
    }

    @Test
    void enabledOverridesADetectedConflict() {
        PacketInterceptionDecision decision =
                PacketInterceptionPolicy.decide(PacketInterceptionMode.ENABLED, withPacketEvents("limboapi"));

        assertTrue(decision.isEnabled());
        assertTrue(decision.getReason().contains("overriding the LimboAPI conflict"), decision.getReason());
    }

    @Test
    void disabledWinsEvenWithoutConflicts() {
        PacketInterceptionDecision decision = PacketInterceptionPolicy.decide(
                PacketInterceptionMode.DISABLED, withPacketEvents());

        assertFalse(decision.isEnabled());
        assertEquals("'proxy.packet_interception' is set to disabled", decision.getReason());
    }

    @Test
    void conflictListsUseTheSerialComma() {
        assertEquals("", PacketInterceptionPolicy.joinWithSerialComma(Collections.<String>emptyList()));
        assertEquals("A", PacketInterceptionPolicy.joinWithSerialComma(Collections.singletonList("A")));
        assertEquals("A and B", PacketInterceptionPolicy.joinWithSerialComma(Arrays.asList("A", "B")));
        assertEquals("A, B, and C", PacketInterceptionPolicy.joinWithSerialComma(Arrays.asList("A", "B", "C")));
        assertEquals("A, B, C, and D",
                PacketInterceptionPolicy.joinWithSerialComma(Arrays.asList("A", "B", "C", "D")));
    }

    @Test
    void theConfiguredModeIsReadAsAWordOrASwitch() {
        RecordingPluginLogger logger = new RecordingPluginLogger();

        assertEquals(PacketInterceptionMode.AUTO, PacketInterceptionMode.fromConfig(null, logger));
        assertEquals(PacketInterceptionMode.AUTO, PacketInterceptionMode.fromConfig("auto", logger));
        assertEquals(PacketInterceptionMode.ENABLED, PacketInterceptionMode.fromConfig(" Enabled ", logger));
        assertEquals(PacketInterceptionMode.DISABLED, PacketInterceptionMode.fromConfig("DISABLED", logger));
        assertEquals(PacketInterceptionMode.ENABLED, PacketInterceptionMode.fromConfig(true, logger));
        assertEquals(PacketInterceptionMode.DISABLED, PacketInterceptionMode.fromConfig(false, logger));
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void anUnknownModeIsAutoAndIsReported() {
        for (Object unknown : Arrays.asList("nonsense", "", 1, Collections.emptyList())) {
            RecordingPluginLogger logger = new RecordingPluginLogger();

            assertEquals(PacketInterceptionMode.AUTO, PacketInterceptionMode.fromConfig(unknown, logger));
            assertEquals(Collections.singletonList(
                    "proxy.packet_interception in config.yml must be auto, enabled, or disabled; using auto."), logger.warnings());
        }
    }
}
