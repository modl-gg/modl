package dev.simplix.cirrus.common.packet;

import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.sound.Sound;
import com.github.retrooper.packetevents.protocol.sound.SoundCategory;
import com.github.retrooper.packetevents.protocol.sound.Sounds;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntitySoundEffect;
import dev.simplix.cirrus.model.CirrusSoundCategory;
import dev.simplix.cirrus.model.SimpleSound;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class PacketSounds {

    private static final Set<String> REPORTED_UNKNOWN_SOUNDS = ConcurrentHashMap.newKeySet();

    private PacketSounds() {
    }

    public static void playAtPlayer(User user, SimpleSound sound) {
        if (user == null) {
            return;
        }
        Optional<WrapperPlayServerEntitySoundEffect> packet = packetFor(user, sound);
        if (packet.isPresent()) {
            user.sendPacket(packet.get());
        }
    }

    static Optional<WrapperPlayServerEntitySoundEffect> packetFor(User user, SimpleSound sound) {
        ClientVersion clientVersion = user.getClientVersion();
        if (clientVersion == null || clientVersion.isOlderThan(ClientVersion.V_1_14)) {
            return Optional.empty();
        }
        String identifier = sound.sound().identifier();
        Sound resolved = Sounds.getByName(identifier);
        if (resolved == null) {
            if (REPORTED_UNKNOWN_SOUNDS.add(identifier)) {
                log.debug("Menu sound {} is not known to PacketEvents and is not played", identifier);
            }
            return Optional.empty();
        }
        return Optional.of(new WrapperPlayServerEntitySoundEffect(
            resolved,
            category(sound.soundCategory()),
            user.getEntityId(),
            sound.volume(),
            sound.pitch()));
    }

    private static SoundCategory category(CirrusSoundCategory category) {
        if (category == null) {
            return SoundCategory.MASTER;
        }
        switch (category) {
            case MASTER:
                return SoundCategory.MASTER;
            case MUSIC:
                return SoundCategory.MUSIC;
            case RECORDS:
                return SoundCategory.RECORD;
            case WEATHER:
                return SoundCategory.WEATHER;
            case BLOCKS:
                return SoundCategory.BLOCK;
            case HOSTILE:
                return SoundCategory.HOSTILE;
            case NEUTRAL:
                return SoundCategory.NEUTRAL;
            case PLAYERS:
                return SoundCategory.PLAYER;
            case AMBIENT:
                return SoundCategory.AMBIENT;
            case VOICE:
                return SoundCategory.VOICE;
        }
        throw new IllegalArgumentException("Unknown sound category " + category);
    }
}
