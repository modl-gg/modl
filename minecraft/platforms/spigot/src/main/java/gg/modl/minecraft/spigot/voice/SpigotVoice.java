package gg.modl.minecraft.spigot.voice;

import gg.modl.minecraft.core.Scheduler;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.VoiceIntegration;
import gg.modl.minecraft.core.voice.VoicePlayers;
import gg.modl.minecraft.features.voice.VoicePlatform;
import gg.modl.minecraft.spigot.SpigotChat;
import gg.modl.minecraft.voice.plasmo.PlasmoServerIntegration;
import gg.modl.minecraft.voice.svc.SvcBridgeRegistry;
import gg.modl.minecraft.voice.svc.SvcVoiceIntegration;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

public final class SpigotVoice implements VoicePlatform {
    public static final String SIMPLE_VOICE_CHAT = "voicechat";
    public static final String PLASMO_VOICE = "PlasmoVoice";
    private static final String SVC_SERVICE = "de.maxhenkel.voicechat.api.BukkitVoicechatService";

    private final JavaPlugin plugin;
    private final VoicePlayers players;

    public SpigotVoice(JavaPlugin plugin, Scheduler scheduler, SpigotChat chat) {
        this.plugin = plugin;
        this.players = new SpigotVoicePlayers(scheduler, chat);
    }

    public static boolean isVoicePlugin(Plugin candidate) {
        String name = candidate.getName();
        return SIMPLE_VOICE_CHAT.equals(name) || PLASMO_VOICE.equals(name);
    }

    public static void registerBridge(JavaPlugin plugin, PluginLogger logger) {
        PluginManager plugins = plugin.getServer().getPluginManager();
        if (!plugins.isPluginEnabled(SIMPLE_VOICE_CHAT)) return;
        try {
            for (Class<?> service : plugin.getServer().getServicesManager().getKnownServices()) {
                if (!SVC_SERVICE.equals(service.getName())) continue;
                RegisteredServiceProvider<?> registration = plugin.getServer().getServicesManager().getRegistration(service);
                if (registration != null) SvcBridgeRegistry.registerWith(registration.getProvider());
            }
        } catch (RuntimeException | LinkageError failure) {
            logger.debug("[voice] Could not register modl with Simple Voice Chat: " + failure);
        }
    }

    @Override
    public List<VoiceIntegration> integrations() {
        return Arrays.<VoiceIntegration>asList(
                new SvcVoiceIntegration(() -> enabledVersion(SIMPLE_VOICE_CHAT)),
                new PlasmoServerIntegration(() -> enabledVersion(PLASMO_VOICE)));
    }

    @Override
    public VoicePlayers players() {
        return players;
    }

    private @Nullable String enabledVersion(String name) {
        Plugin voicePlugin = plugin.getServer().getPluginManager().getPlugin(name);
        return voicePlugin == null || !voicePlugin.isEnabled() ? null : voicePlugin.getDescription().getVersion();
    }
}
