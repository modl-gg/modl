package gg.modl.minecraft.neoforge.adapter;

import gg.modl.minecraft.modded.adapter.ModdedStart;
import gg.modl.minecraft.neoforge.NeoForgeAdapter;
import net.neoforged.bus.api.IEventBus;

public final class ModlNeoForgeAdapter implements NeoForgeAdapter {
    @Override
    public void initialize(IEventBus modBus) {
        ModdedStart.run(new NeoForgeModdedLoader(modBus));
    }
}
