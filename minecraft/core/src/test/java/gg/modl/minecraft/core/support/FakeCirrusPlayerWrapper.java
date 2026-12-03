package gg.modl.minecraft.core.support;

import dev.simplix.cirrus.model.SimpleSound;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;

import java.util.UUID;

public class FakeCirrusPlayerWrapper implements CirrusPlayerWrapper {
    private final UUID uuid;

    public FakeCirrusPlayerWrapper(UUID uuid) {
        this.uuid = uuid;
    }

    @Override
    public UUID uuid() {
        return uuid;
    }

    @Override
    public Object handle() {
        return null;
    }

    @Override
    public int protocolVersion() {
        return 0;
    }

    @Override
    public void play(SimpleSound sound) {
    }
}
