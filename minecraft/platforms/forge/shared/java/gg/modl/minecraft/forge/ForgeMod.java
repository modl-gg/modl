package gg.modl.minecraft.forge;

import gg.modl.minecraft.modded.adapter.ModdedStart;
import net.minecraftforge.fml.common.Mod;

@Mod(ForgeModIds.MODL)
public final class ForgeMod {
    public ForgeMod() {
        ModdedStart.run(new ForgeModdedLoader());
    }
}
