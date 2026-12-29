package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.util.Throwables;
import gg.modl.update.plugin.PluginUpdateProblem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

final class DiskProblem {
    private static final long BYTES_PER_MEBIBYTE = 1024L * 1024;
    private static final long ALMOST_FULL_BYTES = 16 * BYTES_PER_MEBIBYTE;

    private DiskProblem() {
    }

    static SelfUpdateException of(Path file, IOException failure) {
        long free = freeBytes(file);
        if (free > 0 && free < ALMOST_FULL_BYTES) return full(file, ALMOST_FULL_BYTES, free);
        return new SelfUpdateException(PluginUpdateProblem.NOT_WRITABLE, "modl could not write " + file + " ("
                + Throwables.describe(failure) + ")", failure);
    }

    static void requireFree(Path directory, long bytes) throws SelfUpdateException {
        long free = freeBytes(directory);
        if (free > 0 && free < bytes) throw full(directory, bytes, free);
    }

    private static SelfUpdateException full(Path file, long needed, long free) {
        return new SelfUpdateException(PluginUpdateProblem.DISK_FULL, "the disk of " + file + " has " + free / BYTES_PER_MEBIBYTE
                + " MB free, and the update needs " + needed / BYTES_PER_MEBIBYTE + " MB");
    }

    private static long freeBytes(Path file) {
        Path existing = file.toAbsolutePath();
        while (existing != null && !Files.exists(existing)) existing = existing.getParent();
        if (existing == null) return 0;
        try {
            return Files.getFileStore(existing).getUsableSpace();
        } catch (IOException | SecurityException unknown) {
            return 0;
        }
    }
}
