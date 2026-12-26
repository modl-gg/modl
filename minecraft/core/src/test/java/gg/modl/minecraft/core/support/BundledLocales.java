package gg.modl.minecraft.core.support;

import gg.modl.minecraft.core.locale.LocaleManager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;

public final class BundledLocales {
    private static final String SUFFIX = ".yml";

    private BundledLocales() {
    }

    public static List<String> names() {
        try (Stream<Path> files = Files.list(folder())) {
            List<String> names = files.map(file -> file.getFileName().toString())
                    .filter(file -> file.endsWith(SUFFIX))
                    .map(file -> file.substring(0, file.length() - SUFFIX.length()))
                    .sorted()
                    .collect(Collectors.toList());
            assertFalse(names.isEmpty(), "no bundled locale in " + folder());
            return names;
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    private static Path folder() {
        URL reference = Objects.requireNonNull(LocaleManager.class.getResource(LocaleManager.bundledResource("en_US")));
        try {
            return Paths.get(reference.toURI()).getParent();
        } catch (URISyntaxException malformed) {
            throw new IllegalStateException(malformed);
        }
    }
}
