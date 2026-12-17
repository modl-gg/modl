package gg.modl.minecraft.fabric;

import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;

import java.util.List;
import java.util.stream.Collectors;

public final class FabricMod implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        List<EntrypointContainer<FabricAdapter>> adapters =
                FabricLoader.getInstance().getEntrypointContainers(FabricAdapter.ENTRYPOINT, FabricAdapter.class);
        onlyAdapter(adapters, FabricMods.versionOf(FabricModIds.MINECRAFT)).initialize();
    }

    static FabricAdapter onlyAdapter(List<EntrypointContainer<FabricAdapter>> adapters, String minecraft) {
        if (adapters.size() == 1) return adapters.get(0).getEntrypoint();
        List<String> providers = adapters.stream()
                .map(adapter -> adapter.getProvider().getMetadata().getId())
                .collect(Collectors.toList());
        throw new IllegalStateException("modl needs exactly one Fabric adapter for Minecraft " + minecraft + ", but the loader offers "
                + providers);
    }
}
