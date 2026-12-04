package dev.simplix.cirrus.spigot.wrapper;

import com.github.retrooper.packetevents.PacketEvents;
import dev.simplix.cirrus.model.SimpleSound;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.bukkit.entity.Player;

@RequiredArgsConstructor
@SuppressWarnings("unchecked")
public class SpigotPlayerWrapper implements CirrusPlayerWrapper {

    private final Player handle;

    @Override
    public UUID uuid() {
        return handle.getUniqueId();
    }

    @Override
    public Player handle() {
        return handle;
    }

    @Override
    public int protocolVersion() {
        return PacketEvents.getAPI().getServerManager().getVersion().getProtocolVersion();
    }

    @Override
    public void play(SimpleSound sound) {
        handle.playSound(handle.getLocation(), sound.sound().identifier(), sound.volume(), sound.pitch());
    }
}
