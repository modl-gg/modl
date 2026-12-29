package gg.modl.minecraft.fabric;

import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FabricModTest {
    private static final String MINECRAFT = "1.21.5";

    @Test
    void theOnlyAdapterTheLoaderOffersStartsModl() {
        FabricAdapter adapter = mock(FabricAdapter.class);

        assertSame(adapter, FabricMod.onlyAdapter(Collections.singletonList(container("modl-fabric-1_21_4", adapter)), MINECRAFT));
    }

    @Test
    void noAdapterNamesTheMinecraftVersion() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> FabricMod.onlyAdapter(Collections.emptyList(), MINECRAFT));

        assertTrue(failure.getMessage().contains("Minecraft " + MINECRAFT), failure.getMessage());
    }

    @Test
    void twoAdaptersNameBothProviders() {
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> FabricMod.onlyAdapter(Arrays.asList(
                container("modl-fabric-1_21_1", mock(FabricAdapter.class)),
                container("modl-fabric-1_21_4", mock(FabricAdapter.class))), MINECRAFT));

        assertTrue(failure.getMessage().contains("[modl-fabric-1_21_1, modl-fabric-1_21_4]"), failure.getMessage());
    }

    @SuppressWarnings("unchecked")
    private static EntrypointContainer<FabricAdapter> container(String provider, FabricAdapter adapter) {
        ModMetadata metadata = mock(ModMetadata.class);
        when(metadata.getId()).thenReturn(provider);
        ModContainer mod = mock(ModContainer.class);
        when(mod.getMetadata()).thenReturn(metadata);
        EntrypointContainer<FabricAdapter> container = mock(EntrypointContainer.class);
        when(container.getEntrypoint()).thenReturn(adapter);
        when(container.getProvider()).thenReturn(mod);
        return container;
    }
}
