package gg.modl.backend.player.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gg.modl.backend.player.dto.response.StartupView;
import gg.modl.backend.support.ApplicationJson;
import java.util.List;
import org.junit.jupiter.api.Test;

class MinecraftStartupWireTest {
    @Test
    void theAnswerKeepsTheKeysThePluginReads() {
        StartupView answer = new StartupView("https://panel.example.com", "2026-01-01T00:00:00Z", "instance-1", "lobby",
            true, "", 1, List.of("TOPIC_NETWORK_MODERATION"), true, "3.0.2", "3.1.0",
            "https://github.com/modl-gg/modl/releases/tag/v3.1.0");

        assertWire("""
            {"panelUrl":"https://panel.example.com","timestamp":"2026-01-01T00:00:00Z","serverInstanceId":"instance-1",\
            "serverKeyName":"lobby","realtimeEnabled":true,"realtimeUrl":"","realtimeProtocolVersion":1,\
            "realtimeTopics":["TOPIC_NETWORK_MODERATION"],"networkHub":true,"modlVersion":"3.0.2",\
            "latestVersion":"3.1.0","latestReleaseUrl":"https://github.com/modl-gg/modl/releases/tag/v3.1.0"}""",
            answer);
    }

    @Test
    void valuesThatAreUnknownAreLeftOut() {
        StartupView answer = new StartupView("https://panel.example.com", "2026-01-01T00:00:00Z", "instance-1", null,
            false, "", 1, List.of(), false, "3.0.2", null, null);

        assertWire("""
            {"panelUrl":"https://panel.example.com","timestamp":"2026-01-01T00:00:00Z","serverInstanceId":"instance-1",\
            "realtimeEnabled":false,"realtimeUrl":"","realtimeProtocolVersion":1,"realtimeTopics":[],\
            "networkHub":false,"modlVersion":"3.0.2"}""",
            answer);
    }

    private static void assertWire(String expected, StartupView answer) {
        assertEquals(ApplicationJson.MAPPER.readTree(expected),
            ApplicationJson.MAPPER.readTree(ApplicationJson.MAPPER.writeValueAsString(answer)));
    }
}
