package gg.modl.minecraft.spigot;

import gg.modl.minecraft.bungeechat.ChatComponents;
import gg.modl.minecraft.core.text.ChatText;
import net.md_5.bungee.api.chat.BaseComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public final class SpigotChat {
    private SpigotChat() {
    }

    public static void send(CommandSender recipient, String legacyText) {
        send(recipient, ChatText.fromLegacy(legacyText));
    }

    public static void send(CommandSender recipient, ChatText text) {
        CommandSender reader = reader(recipient);
        if (reader instanceof Player) {
            send((Player) reader, lines(text));
        } else {
            reader.sendMessage(text.legacyText());
        }
    }

    public static List<BaseComponent[]> lines(ChatText text) {
        List<BaseComponent[]> lines = new ArrayList<>();
        for (ChatText line : text.lines()) lines.add(ChatComponents.of(line));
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
