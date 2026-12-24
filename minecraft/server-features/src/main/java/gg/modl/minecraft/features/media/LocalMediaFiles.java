package gg.modl.minecraft.features.media;

import gg.modl.minecraft.core.util.OwnerOnlyFiles;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class LocalMediaFiles {
    public static final long SWEEP_DELAY_SECONDS = 1L;
    public static final long SWEEP_PERIOD_SECONDS = 5L * 60L;
    public static final String VOICE_DIRECTORY = "voice";
    private static final String PARTIAL_SUFFIX = ".partial";

    private final Path directory;
    private final MediaFileLimits limits;

    public LocalMediaFiles(Path directory, MediaFileLimits limits) {
        this.directory = directory;
        this.limits = limits;
    }

    public static LocalMediaFiles voiceIn(Path dataFolder) {
        return new LocalMediaFiles(dataFolder.resolve(VOICE_DIRECTORY), MediaFileLimits.VOICE);
    }

    public Path directory() {
        return directory;
    }

    public OutputStream create(Path file) throws IOException {
        OwnerOnlyFiles.createDirectories(directory);
        return OwnerOnlyFiles.createFile(file);
    }

    public int sweep(long nowMillis) {
        File[] listed = directory.toFile().listFiles(File::isFile);
        if (listed == null) return 0;
        List<File> kept = new ArrayList<>();
        int deleted = 0;
        for (File file : listed) {
            if (expired(file, nowMillis)) {
                if (file.delete()) deleted++;
            } else {
                kept.add(file);
            }
        }
        long total = 0;
        for (File file : kept) total += file.length();
        File[] oldestFirst = kept.toArray(new File[0]);
        Arrays.sort(oldestFirst, Comparator.comparingLong(File::lastModified).thenComparing(File::getName));
        for (File file : oldestFirst) {
            if (total <= limits.getMaxTotalBytes()) break;
            if (nowMillis - file.lastModified() <= limits.getPartialTtlMillis()) continue;
            long size = file.length();
            if (file.delete()) {
                total -= size;
                deleted++;
            }
        }
        return deleted;
    }

    private boolean expired(File file, long nowMillis) {
        long ttl = file.getName().endsWith(PARTIAL_SUFFIX) ? limits.getPartialTtlMillis() : limits.getLeftoverTtlMillis();
        return nowMillis - file.lastModified() > ttl;
    }
}
