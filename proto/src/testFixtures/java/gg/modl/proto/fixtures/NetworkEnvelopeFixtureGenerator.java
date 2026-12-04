package gg.modl.proto.fixtures;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class NetworkEnvelopeFixtureGenerator {
    private NetworkEnvelopeFixtureGenerator() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("Usage: NetworkEnvelopeFixtureGenerator <fixture directory>");
        Path directory = Paths.get(args[0]);
        Files.createDirectories(directory);
        for (NetworkEnvelopeFixtures fixture : NetworkEnvelopeFixtures.values()) {
            Files.write(directory.resolve(fixture.fileName()), NetworkEnvelopeFixtureMessages.of(fixture).toByteArray());
        }
        Set<String> current = fixtureFileNames();
        for (Path file : fixtureFiles(directory)) {
            if (!current.contains(file.getFileName().toString())) Files.delete(file);
        }
    }

    public static Set<String> fixtureFileNames() {
        Set<String> names = new HashSet<>();
        for (NetworkEnvelopeFixtures fixture : NetworkEnvelopeFixtures.values()) names.add(fixture.fileName());
        return names;
    }

    public static List<Path> fixtureFiles(Path directory) throws IOException {
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory, "*" + NetworkEnvelopeFixtures.EXTENSION)) {
            for (Path entry : entries) files.add(entry);
        }
        return files;
    }
}
