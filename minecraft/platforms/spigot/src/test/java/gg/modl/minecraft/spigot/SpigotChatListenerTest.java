package gg.modl.minecraft.spigot;

import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SpigotChatListenerTest {

    @Test
    void commandsAnotherPluginAlreadyRefusedAreNotCheckedAgain() throws NoSuchMethodException {
        EventHandler handler = SpigotChatListener.class
                .getMethod("onCommandPreprocess", PlayerCommandPreprocessEvent.class).getAnnotation(EventHandler.class);

        assertTrue(handler.ignoreCancelled());
    }
}
