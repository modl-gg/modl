package gg.modl.minecraft.core;

import gg.modl.minecraft.core.chat.PrivateMessageCommands;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrivateMessageCommandsConfigTest {
    private final RecordingPluginLogger logger = new RecordingPluginLogger();

    @Test
    void theDefaultsCheckRepliesFromTheFirstWordAndMessagesAfterTheRecipient() {
        Map<Integer, List<String>> defaults = PluginConfiguration.loadPrivateMessageCommands(Collections.emptyMap(), logger)
                .commandsByTextWord();

        assertEquals(Arrays.asList("r", "reply"), defaults.get(1));
        assertTrue(defaults.get(2).containsAll(Arrays.asList("msg", "tell", "w", "whisper", "m", "pm", "message")));
        assertEquals(Collections.emptyList(), logger.warnings());
    }

    @Test
    void configuredCommandsReplaceTheDefaultsAndBadWordNumbersAreSkipped() {
        Map<String, Object> commands = new LinkedHashMap<>();
        commands.put("dm", 2);
        commands.put("re", "1");
        commands.put("bad", 9);

        PrivateMessageCommands loaded = load(commands);

        assertEquals(Collections.singletonList("re"), loaded.commandsByTextWord().get(1));
        assertEquals(Collections.singletonList("dm"), loaded.commandsByTextWord().get(2));
        assertEquals(1, logger.warnings().size());
    }

    @Test
    void anotherShapeWarnsAndKeepsTheDefaults() {
        PrivateMessageCommands loaded = load(Arrays.asList("msg", "tell"));

        assertEquals(Arrays.asList("r", "reply"), loaded.commandsByTextWord().get(1));
        assertEquals(1, logger.warnings().size());
    }

    private PrivateMessageCommands load(Object commands) {
        return PluginConfiguration.loadPrivateMessageCommands(
                Collections.singletonMap("live_moderation", Collections.singletonMap("private_message_commands", commands)), logger);
    }
}
