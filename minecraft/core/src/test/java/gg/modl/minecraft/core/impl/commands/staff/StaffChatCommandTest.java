package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.PluginLoader;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.config.ConfigManager.StaffChatConfig;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static java.util.Collections.singletonList;
import static org.junit.jupiter.api.Assertions.assertEquals;

class StaffChatCommandTest {
    @TempDir
    Path dataDirectory;

    private final FakePlatform platform = new FakePlatform();
    private final FakeCommandActor console = FakeCommandActor.console();
    private PluginLoader loader;

    @BeforeEach
    void loadCommands() {
        loader = PluginLoader.create(platform, dataDirectory, new ChatMessageCache(), () -> CoreState.RUNNING,
                new LoadedDriverLibraries(), false, false);
    }

    @AfterEach
    void unloadCommands() {
        loader.shutdown();
    }

    @Test
    void theConsoleSeesItsStaffChatMessageEvenWithNoStaffOnline() {
        platform.lamp().dispatch(console, "staffchat hello from console");

        ChatText consoleName = loader.getLocaleManager().consoleWord();
        String line = StaffChatConfig.packagedDefaults().formatMessage(consoleName, consoleName, "hello from console").legacyText();
        assertEquals(singletonList(line), platform.staffBroadcasts());
        assertEquals(singletonList(line), console.messages());
    }
}
