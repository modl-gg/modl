package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.api.LibraryRecord;
import gg.modl.minecraft.core.Libraries;
import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.selfupdate.UpdateSite;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.support.TestUpdateSite;
import gg.modl.minecraft.core.util.PluginLogger;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StartWithoutLibrariesTest {
    private static final String REASON = "The libraries could not be downloaded.";

    @TempDir
    Path dataFolder;

    @ParameterizedTest
    @EnumSource(PlatformType.class)
    void theLifecycleStartsAndReportsAFailedDownloadBeforeAnyLibraryIsLoaded(PlatformType platform) throws Exception {
        try (URLClassLoader bare = new URLClassLoader(classPathWithoutLibraries(), ClassLoader.getSystemClassLoader().getParent())) {
            assertThrows(ClassNotFoundException.class, () -> bare.loadClass("org.yaml.snakeyaml.Yaml"));

            assertEquals(REASON, start(bare, platform));
        }
    }

    @SuppressWarnings("unchecked")
    private String start(ClassLoader bare, PlatformType platform) throws ReflectiveOperationException {
        BiFunction<String, Path, String> start = (BiFunction<String, Path, String>) bare.loadClass(FailedDownload.class.getName())
                .getConstructor().newInstance();
        return start.apply(platform.name(), dataFolder);
    }

    private static URL[] classPathWithoutLibraries() throws MalformedURLException {
        List<URL> kept = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            Path path = Paths.get(entry);
            if (!isRuntimeLibrary(path.getFileName().toString())) kept.add(path.toUri().toURL());
        }
        return kept.toArray(new URL[0]);
    }

    private static boolean isRuntimeLibrary(String fileName) {
        for (PlatformType platform : PlatformType.values()) {
            for (LibraryRecord library : Libraries.forPlatform(platform)) {
                if (fileName.startsWith(library.getArtifactId() + "-")) return true;
            }
        }
        return false;
    }

    public static final class FailedDownload implements BiFunction<String, Path, String> {
        @Override
        public String apply(String platform, Path dataFolder) {
            RecordingPluginLogger logger = new RecordingPluginLogger();
            PluginLifecycle lifecycle = new PluginLifecycle(new BareHost(PlatformType.valueOf(platform), dataFolder, logger),
                    DetectedForwarding.none());
            lifecycle.load(() -> {
                throw new UnmetPrerequisiteException(StartupFailure.of(REASON, "Check the connection."));
            });
            try {
                lifecycle.failClosed(REASON, "Check the connection.");
                return logger.severes().stream().filter(line -> line.contains(REASON)).findFirst().map(line -> REASON)
                        .orElse(String.valueOf(logger.severes()));
            } finally {
                lifecycle.shutdown();
            }
        }
    }

    private static final class BareHost implements PluginHost {
        private final PlatformType platform;
        private final Path dataFolder;
        private final PluginLogger logger;

        private BareHost(PlatformType platform, Path dataFolder, PluginLogger logger) {
            this.platform = platform;
            this.dataFolder = dataFolder;
            this.logger = logger;
        }

        @Override
        public PlatformType platformType() {
            return platform;
        }

        @Override
        public Path dataFolder() {
            return dataFolder;
        }

        @Override
        public PluginLogger logger() {
            return logger;
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public Optional<StartupFailure> unmetRequirement() {
            return Optional.empty();
        }

        @Override
        public UpdateSite updateSite() {
            return TestUpdateSite.swappedAtStop(dataFolder.resolve("modl.jar"));
        }

        @Override
        public Set<Integer> gamePorts() {
            return Collections.emptySet();
        }
    }
}
