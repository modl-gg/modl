package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.plugin.PluginUpdateProblem;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;

final class RunningJar {
    private static final String JARS = "*.jar";

    private final Path file;
    private final Path directory;
    private final long size;
    private final long modifiedMillis;

    private RunningJar(Path file, Path directory, long size, long modifiedMillis) {
        this.file = file;
        this.directory = directory;
        this.size = size;
        this.modifiedMillis = modifiedMillis;
    }

    static RunningJar at(Path reported) throws SelfUpdateException {
        Path file = reported.toAbsolutePath().normalize();
        Path directory = file.getParent();
        try {
            BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
            if (directory == null || !attributes.isRegularFile()) throw notFound(file);
            return new RunningJar(file, directory, attributes.size(), attributes.lastModifiedTime().toMillis());
        } catch (IOException missing) {
            throw notFound(file);
        }
    }

    Path file() {
        return file;
    }

    Path directory() {
        return directory;
    }

    String name() {
        return file.getFileName().toString();
    }

    long size() {
        return size;
    }

    void requireReplaceable() throws SelfUpdateException {
        if (Files.isSymbolicLink(file)) {
            throw new SelfUpdateException(PluginUpdateProblem.JAR_LINKED, file + " is a link to another file");
        }
        requireUnchanged();
        Optional<Path> other = otherModlJar();
        if (other.isPresent()) {
            throw new SelfUpdateException(PluginUpdateProblem.JAR_DUPLICATED, directory + " holds a second modl file ("
                    + other.get().getFileName() + "), so remove the one this server should not use");
        }
        if (!Files.isWritable(directory) || !Files.isWritable(file)) {
            throw new SelfUpdateException(PluginUpdateProblem.NOT_WRITABLE, "modl may not write to " + file);
        }
    }

    void requireUnchanged() throws SelfUpdateException {
        if (!unchanged()) {
            throw new SelfUpdateException(PluginUpdateProblem.JAR_CHANGED, file + " was replaced since this server started, so"
                    + " restart it first");
        }
    }

    boolean unchanged() {
        try {
            BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
            return attributes.isRegularFile() && attributes.size() == size
                    && attributes.lastModifiedTime().toMillis() == modifiedMillis;
        } catch (IOException missing) {
            return false;
        }
    }

    private Optional<Path> otherModlJar() {
        try (DirectoryStream<Path> jars = Files.newDirectoryStream(directory, JARS)) {
            for (Path jar : jars) {
                if (!jar.getFileName().equals(file.getFileName()) && ModlJar.is(jar)) return Optional.of(jar);
            }
            return Optional.empty();
        } catch (IOException | DirectoryIteratorException unlisted) {
            return Optional.empty();
        }
    }

    private static SelfUpdateException notFound(Path file) {
        return new SelfUpdateException(PluginUpdateProblem.JAR_NOT_FOUND, "modl does not run from a file it can replace (" + file + ")");
    }
}
