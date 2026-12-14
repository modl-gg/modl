package gg.modl.minecraft.fabric;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public final class FabricMods {
    public static final String MINECRAFT = "minecraft";
    public static final String LOADER = "fabricloader";
    public static final String PACKET_EVENTS = "packetevents";
    public static final String FABRIC_PROXY_LITE = "fabricproxy-lite";

    private FabricMods() {
    }

    public static boolean isLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId.toLowerCase(Locale.ROOT));
    }

    public static String versionOf(String modId) {
        return FabricLoader.getInstance().getModContainer(modId)
                .map(ModContainer::getMetadata)
                .map(metadata -> metadata.getVersion().getFriendlyString())
                .orElseThrow(() -> new IllegalStateException(modId + " is not loaded"));
    }
}
