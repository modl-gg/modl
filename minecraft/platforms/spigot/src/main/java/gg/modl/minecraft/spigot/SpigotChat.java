package gg.modl.minecraft.spigot;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.chat.ChatTypes;
import com.github.retrooper.packetevents.protocol.player.User;
import gg.modl.minecraft.adventurechat.AdventureComponents;
import gg.modl.minecraft.bungeechat.ChatComponents;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.PublicMethods;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.UUID;

public final class SpigotChat {
    private final ChatComponents components;
    private final @Nullable Method componentActionBar;

    SpigotChat(ChatComponents components, @Nullable Method componentActionBar) {
        this.components = components;
        this.componentActionBar = componentActionBar;
    }

    public static SpigotChat detect(PluginLogger logger) {
        Class<?> component = AdventureComponentClass.find();
        Method actionBar = component == null ? null
                : PublicMethods.instanceWithParameters(Player.class, "sendActionBar", component).orElse(null);
        if (actionBar == null) logger.debug("This server has no component action bar API; action bars go through PacketEvents.");
        return new SpigotChat(ChatComponents.detect(logger), actionBar);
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

    public void sendTo(UUID player, ChatText text) {
        Player online = Bukkit.getPlayer(player);
        if (online != null && online.isOnline()) send(online, text);
    }

    public void sendActionBarTo(UUID player, ChatText text) {
        Player online = Bukkit.getPlayer(player);
        if (online != null && online.isOnline()) sendActionBar(online, text);
    }

    public void sendActionBar(Player player, ChatText text) {
        Method actionBar = componentActionBar;
        if (actionBar != null && invoke(actionBar, player, AdventureComponents.of(text))) return;
        sendActionBarPacket(player, text);
    }

    @SuppressWarnings("deprecation")
    private static void sendActionBarPacket(Player player, ChatText text) {
        User user = PacketEvents.getAPI().getPlayerManager().getUser(player);
        if (user != null) user.sendMessage(actionBarPacketText(text), ChatTypes.GAME_INFO);
    }

    static Component actionBarPacketText(ChatText text) {
        return Component.text(text.legacyText());
    }

    private static boolean invoke(Method method, Object target, Object argument) {
        try {
            method.invoke(target, argument);
            return true;
        } catch (ReflectiveOperationException | RuntimeException unsupported) {
            return false;
        }
    }

    private static CommandSender reader(CommandSender recipient) {
        CommandSender reader = recipient;
        while (reader instanceof ProxiedCommandSender) reader = ((ProxiedCommandSender) reader).getCaller();
        return reader;
    }
}
