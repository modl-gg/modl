package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.features.media.LocalMediaFiles;
import gg.modl.minecraft.features.media.MediaFileLimits;
import gg.modl.minecraft.replay.recording.ReplayOutput;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;

final class LocalReplayFiles implements ReplayOutput {
    private static final String DIRECTORY = "replays";

    private final LocalMediaFiles files;

    LocalReplayFiles(Path directory) {
        this.files = new LocalMediaFiles(directory, MediaFileLimits.REPLAYS);
    }

    static LocalReplayFiles of(JavaPlugin plugin) {
        return new LocalReplayFiles(plugin.getDataFolder().toPath().resolve(DIRECTORY));
    }

    @Override
    public Path directory() {
        return files.directory();
    }

    @Override
    public OutputStream create(Path file) throws IOException {
        return files.create(file);
    }

    int sweep(long nowMillis) {
        return files.sweep(nowMillis);
    }
}
