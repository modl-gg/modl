package gg.modl.minecraft.neoforge;

import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;

final class MinecraftRelease {
    private MinecraftRelease() {
    }

    static String version() {
        ModFileInfo minecraft = LoadingModList.get().getModFileById(NeoForgeModIds.MINECRAFT);
        return minecraft.getMods().get(0).getVersion().toString();
    }
}
