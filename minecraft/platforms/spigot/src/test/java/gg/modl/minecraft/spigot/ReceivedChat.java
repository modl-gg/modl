package gg.modl.minecraft.spigot;

import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public final class ReceivedChat {
    private final List<BaseComponent[]> messages = new CopyOnWriteArrayList<>();

    private ReceivedChat() {
    }

    public static ReceivedChat of(Player player) {
        ReceivedChat received = new ReceivedChat();
        Player.Spigot spigot = mock(Player.Spigot.class);
        doAnswer(invocation -> {
            List<BaseComponent> components = new ArrayList<>();
            for (Object argument : invocation.getArguments()) {
                if (argument instanceof BaseComponent component) components.add(component);
                if (argument instanceof BaseComponent[] array) components.addAll(Arrays.asList(array));
            }
            received.messages.add(components.toArray(new BaseComponent[0]));
            return null;
        }).when(spigot).sendMessage(any(BaseComponent[].class));
        when(player.spigot()).thenReturn(spigot);
        return received;
    }

    public List<BaseComponent[]> messages() {
        return messages;
    }

    public List<String> plainLines() {
        List<String> lines = new ArrayList<>();
        for (BaseComponent[] message : messages) lines.add(BaseComponent.toPlainText(message));
        return lines;
    }
}
