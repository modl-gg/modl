package gg.modl.minecraft.spigot.voice;

import gg.modl.minecraft.core.Scheduler;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.voice.VoicePlayers;
import gg.modl.minecraft.spigot.SpigotChat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;

final class SpigotVoicePlayers implements VoicePlayers {
    private final Scheduler scheduler;
    private final SpigotChat chat;

    SpigotVoicePlayers(Scheduler scheduler, SpigotChat chat) {
        this.scheduler = scheduler;
        this.chat = chat;
    }

    @Override
    public void runForPlayer(UUID player, Runnable task) {
        scheduler.runForPlayer(player, task);
    }

    @Override
    public void sendActionBar(UUID player, ChatText text) {
        Player online = Bukkit.getPlayer(player);
        if (online != null && online.isOnline()) chat.sendActionBar(online, text);
    }

    @Override
    public void sendMessage(UUID player, ChatText text) {
        Player online = Bukkit.getPlayer(player);
        if (online != null && online.isOnline()) chat.send(online, text);
    }

    @Override
    public boolean hasPermission(UUID player, String node) {
        Player online = Bukkit.getPlayer(player);
        return online != null && online.hasPermission(node);
    }
}
