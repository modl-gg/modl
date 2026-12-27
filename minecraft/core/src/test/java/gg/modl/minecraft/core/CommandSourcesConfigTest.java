package gg.modl.minecraft.core;

import gg.modl.minecraft.core.command.CommandSourceSettings;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandSourcesConfigTest {
    private final RecordingPluginLogger logger = new RecordingPluginLogger();

    @Test
    void bothSourcesAreOffByDefault() {
        assertEquals(CommandSourceSettings.NONE, PluginConfiguration.loadCommandSources(Collections.emptyMap(), logger));
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void eachSwitchIsReadOnItsOwn() {
        assertEquals(new CommandSourceSettings(true, false), load(true, null));
        assertEquals(new CommandSourceSettings(false, true), load(null, true));
        assertEquals(new CommandSourceSettings(true, true), load(true, true));
        assertTrue(logger.warnings().isEmpty(), logger.warnings().toString());
    }

    @Test
    void aValueThatIsNotABooleanWarnsAndStaysOff() {
        assertEquals(CommandSourceSettings.NONE, load("maybe", 2));
        assertEquals(2, logger.warnings().size(), logger.warnings().toString());
    }

    @Test
    void aSectionOfAnotherShapeWarnsAndStaysOff() {
        assertEquals(CommandSourceSettings.NONE,
                PluginConfiguration.loadCommandSources(Collections.singletonMap("command_sources", true), logger));
        assertEquals(1, logger.warnings().size(), logger.warnings().toString());
    }

    private CommandSourceSettings load(Object commandBlocks, Object executeAs) {
        Map<String, Object> sources = new HashMap<>();
        if (commandBlocks != null) sources.put("command_blocks", commandBlocks);
        if (executeAs != null) sources.put("execute_as", executeAs);
        return PluginConfiguration.loadCommandSources(Collections.singletonMap("command_sources", sources), logger);
    }
}
