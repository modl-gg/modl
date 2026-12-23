package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.voice.VoiceIntegration;
import gg.modl.minecraft.core.voice.VoicePlayers;
import gg.modl.minecraft.features.voice.VoicePlatform;
import gg.modl.minecraft.modded.adapter.ModdedLoader;
import gg.modl.minecraft.modded.adapter.ModdedServer;
import gg.modl.minecraft.modded.adapter.text.ModdedText;
import gg.modl.minecraft.voice.plasmo.PlasmoServerIntegration;
import gg.modl.minecraft.voice.svc.SvcVoiceIntegration;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

final class ModdedVoice implements VoicePlatform, VoicePlayers {
    static final String SIMPLE_VOICE_CHAT = "voicechat";
    static final String PLASMO_VOICE = "plasmovoice";

    private final ModdedLoader loader;
    private final ModdedServer server;

    ModdedVoice(ModdedLoader loader, ModdedServer server) {
        this.loader = loader;
        this.server = server;
    }

    @Override
    public List<VoiceIntegration> integrations() {
        return Arrays.<VoiceIntegration>asList(
                new SvcVoiceIntegration(() -> loader.modVersion(SIMPLE_VOICE_CHAT)),
                new PlasmoServerIntegration(() -> loader.modVersion(PLASMO_VOICE)));
    }

    @Override
    public VoicePlayers players() {
        return this;
    }

    @Override
    public void runForPlayer(UUID player, Runnable task) {
        server.runForPlayer(player, task);
    }

    @Override
    public void sendActionBar(UUID player, ChatText text) {
        ServerPlayer online = server.player(player);
        if (online != null) online.sendSystemMessage(ModdedText.colored(text), true);
    }

    @Override
    public void sendMessage(UUID player, ChatText text) {
        ServerPlayer online = server.player(player);
        if (online != null) online.sendSystemMessage(ModdedText.colored(text));
    }

    @Override
    public boolean hasPermission(UUID player, String node) {
        return false;
    }
}
