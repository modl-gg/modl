package gg.modl.minecraft.spigot;

import gg.modl.minecraft.bungeechat.ChatComponents;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.entity.Player;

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
            Player player = (Player) reader;
            for (ChatText line : text.lines()) player.spigot().sendMessage(components.of(line));
        } else {
            reader.sendMessage(text.legacyText());
        }
    }

    private static CommandSender reader(CommandSender recipient) {
        CommandSender reader = recipient;
        while (reader instanceof ProxiedCommandSender) reader = ((ProxiedCommandSender) reader).getCaller();
        return reader;
    }
}
