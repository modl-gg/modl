package gg.modl.minecraft.voice.plasmo;

import su.plo.slib.api.server.entity.player.McServerPlayer;
import su.plo.slib.api.server.position.ServerPos3d;
import su.plo.slib.api.server.world.McServerWorld;
import su.plo.voice.api.server.player.VoiceServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

final class PlasmoPlayers {
    static final McServerWorld OVERWORLD = world("minecraft:overworld");
    static final McServerWorld NETHER = world("minecraft:the_nether");

    private PlasmoPlayers() {
    }

    static VoiceServerPlayer at(UUID uuid, McServerWorld world, double x) {
        return player(uuid, world, x, true, false);
    }

    static VoiceServerPlayer player(UUID uuid, McServerWorld world, double x, boolean hasVoiceChat, boolean voiceDisabled) {
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put("getUuid", args -> uuid);
        answers.put("getServerPosition", args -> position(world, x));
        McServerPlayer player = Fakes.of(McServerPlayer.class, answers);
        Map<String, Function<Object[], Object>> voice = Fakes.answers();
        voice.put("getInstance", args -> player);
        voice.put("hasVoiceChat", args -> hasVoiceChat);
        voice.put("isVoiceDisabled", args -> voiceDisabled);
        return Fakes.of(VoiceServerPlayer.class, voice);
    }

    static ServerPos3d position(McServerWorld world, double x) {
        return new ServerPos3d(world, x, 64, 0);
    }

    private static McServerWorld world(String key) {
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put("getKey", args -> key);
        return Fakes.of(McServerWorld.class, answers);
    }
}
