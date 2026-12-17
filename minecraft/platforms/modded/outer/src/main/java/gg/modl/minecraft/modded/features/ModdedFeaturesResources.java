package gg.modl.minecraft.modded.features;

import gg.modl.minecraft.features.FeaturesResources;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class ModdedFeaturesResources implements FeaturesResources {
    private final Path dataFolder;

    public ModdedFeaturesResources(Path dataFolder) {
        this.dataFolder = dataFolder;
    }

    @Override
    public Path getDataFolder() {
        return dataFolder;
    }

    @Override
    public void saveDefaultResource(String resourcePath) {
        Path target = dataFolder.resolve(resourcePath);
        if (Files.exists(target)) return;
        try (InputStream packaged = ModdedFeaturesResources.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (packaged == null) throw new IllegalArgumentException("The mod jar has no " + resourcePath);
            Files.createDirectories(target.getParent());
            Files.copy(packaged, target);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not write " + target, failure);
        }
    }
}
