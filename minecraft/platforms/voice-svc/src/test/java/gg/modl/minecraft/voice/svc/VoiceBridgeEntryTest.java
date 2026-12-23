package gg.modl.minecraft.voice.svc;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VoiceBridgeEntryTest {
    @Test
    void theFixturePinsEveryBridgeKeyAndEventKind() throws IOException, URISyntaxException {
        List<String> expected = new ArrayList<>();
        expected.add(VoiceBridgeEntry.HEADER);
        for (VoiceBridgeEntry entry : VoiceBridgeEntry.values()) expected.add(entry.fixtureLine());
        for (String kind : VoiceBridgeEntry.eventKinds()) expected.add("kind " + kind);
        assertEquals(expected, fixture());
    }

    @Test
    void everyValueTypeIsAJdkType() {
        for (VoiceBridgeEntry entry : VoiceBridgeEntry.values()) {
            assertEquals(null, entry.type().getClassLoader(), entry.key());
        }
    }

    private static List<String> fixture() throws IOException, URISyntaxException {
        URL fixture = Objects.requireNonNull(VoiceBridgeEntryTest.class.getResource("voice-bridge.txt"));
        List<String> lines = new ArrayList<>();
        for (String line : Files.readAllLines(Paths.get(fixture.toURI()), StandardCharsets.UTF_8)) {
            if (!line.trim().isEmpty()) lines.add(line);
        }
        return lines;
    }
}
