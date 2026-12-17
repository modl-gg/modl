package gg.modl.minecraft.spigot;

import gg.modl.minecraft.bungeechat.ChatComponents;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public final class SpigotChat {
    private final ChatComponents components;

    public SpigotChat(ChatComponents components) {
        this.components = components;
    }

    public static SpigotChat detect(PluginLogger logger) {
        return new SpigotChat(ChatComponents.detect(logger));
    }

    public void send(CommandSender recipient, String legacyText) {
        send(recipient, ChatText.fromLegacy(legacyText));
    }

    public void send(CommandSender recipient, ChatText text) {
        CommandSender reader = reader(recipient);
        if (reader instanceof Player) {
            send((Player) reader, lines(text));
        } else {
            reader.sendMessage(text.legacyText());
        }
    }

    public List<BaseComponent[]> lines(ChatText text) {
        List<BaseComponent[]> lines = new ArrayList<>();
        for (ChatText line : text.lines()) lines.add(components.of(line));
        return lines;
    }

    public static void send(Player player, List<BaseComponent[]> lines) {
        for (BaseComponent[] line : lines) player.spigot().sendMessage(line);
    }

    private static CommandSender reader(CommandSender recipient) {
        CommandSender reader = recipient;
        while (reader instanceof ProxiedCommandSender) reader = ((ProxiedCommandSender) reader).getCaller();
        return reader;
    }
}
