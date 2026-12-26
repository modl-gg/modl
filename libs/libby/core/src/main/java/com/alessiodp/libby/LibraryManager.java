package com.alessiodp.libby;

import com.alessiodp.libby.classloader.ClassLoaderHelper;
import com.alessiodp.libby.download.ArtifactDownloader;
import com.alessiodp.libby.download.AtomicFiles;
import com.alessiodp.libby.download.TransferListener;
import com.alessiodp.libby.logging.LogLevel;
import com.alessiodp.libby.logging.Logger;
import com.alessiodp.libby.relocation.Relocation;
import com.alessiodp.libby.relocation.RelocationHelper;
import com.alessiodp.libby.logging.adapters.LogAdapter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.util.Objects.requireNonNull;

/**
 * A runtime dependency manager for java applications.
 * <p>
 * The library manager can resolve a dependency jar through the configured
 * Maven repositories, download it into a local cache, relocate it and then
 * load it into the classloader classpath.
 * <p>
 * Transitive dependencies for a library aren't downloaded automatically and
 * must be explicitly loaded like every other library.
 * <p>
 * It's recommended that libraries are relocated to prevent any namespace
 * conflicts with different versions of the same library bundled with other
 * java applications or maybe even bundled with the server itself.
 *
 * @see Library
 */
public abstract class LibraryManager {
    private static final List<Library> TOOLS = Collections.unmodifiableList(
            Stream.concat(RelocationHelper.LIBRARIES.stream(), ClassLoaderHelper.AGENT_LIBRARIES.stream())
                    .collect(Collectors.toList()));
    private static final String RELOCATION_DIGEST_SUFFIX = ".sha256";
    private static final int RELOCATION_DIGEST_LENGTH = 64;
    private static final String PARTIAL_SUFFIX = ".part";
    private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();

    /**
     * Wrapped logger
     */
    protected final Logger logger;

    private final ArtifactDownloader downloader;

    /**
     * Directory where downloaded library jars are saved to
     */
    protected final Path saveDirectory;

    /**
     * Maven repositories used to resolve artifacts
     */
    protected final Set<String> repositories = new LinkedHashSet<>();

    private RelocationHelper relocator;

    /**
     * Creates a new library manager.
     *
     * @param logAdapter    logging adapter
     * @param dataDirectory data directory
     * @deprecated Use {@link LibraryManager#LibraryManager(LogAdapter, Path, String)}
     */
    @Deprecated
    protected LibraryManager(@NotNull LogAdapter logAdapter, @NotNull Path dataDirectory) {
        logger = new Logger(requireNonNull(logAdapter, "logAdapter"));
        downloader = new ArtifactDownloader(logger);
        saveDirectory = requireNonNull(dataDirectory, "dataDirectory").toAbsolutePath().resolve("lib");
    }

    /**
     * Creates a new library manager.
     *
     * @param logAdapter    logging adapter
     * @param dataDirectory data directory
     * @param directoryName download directory name
     */
    protected LibraryManager(@NotNull LogAdapter logAdapter, @NotNull Path dataDirectory, @NotNull String directoryName) {
        logger = new Logger(requireNonNull(logAdapter, "logAdapter"));
        downloader = new ArtifactDownloader(logger);
        saveDirectory = requireNonNull(dataDirectory, "dataDirectory").toAbsolutePath().resolve(requireNonNull(directoryName, "directoryName"));
    }

    /**
     * Adds a file to the classloader classpath.
     *
     * @param file the file to add
     */
    protected abstract void addToClasspath(@NotNull Path file);

    /**
     * Gets the logging level for this library manager.
     *
     * @return log level
     */
    @NotNull
    public LogLevel getLogLevel() {
        return logger.getLevel();
    }

    /**
     * Sets the logging level for this library manager.
     * <p>
     * By setting this value, the library manager's logger will not log any
     * messages with a level less severe than the configured level. This can be
     * useful for silencing the download and relocation logging.
     * <p>
     * Setting this value to {@link LogLevel#WARN} would silence informational
     * logging but still print important things like invalid checksum warnings.
     *
     * @param level the log level to set
     */
    public void setLogLevel(@NotNull LogLevel level) {
        logger.setLevel(level);
    }

    /**
     * Gets the logger of this library manager.
     *
     * @return the logger
     */
    @NotNull
    public Logger getLogger() {
        return logger;
    }

    /**
     * Gets the currently added repositories used to resolve artifacts.
     * <p>
     * For each library without direct download URLs this list is traversed
     * to download artifacts.
     *
     * @return current repositories
     */
    @NotNull
    public Collection<String> getRepositories() {
        List<String> urls;
        synchronized (repositories) {
            urls = new LinkedList<>(repositories);
        }

        return Collections.unmodifiableList(urls);
    }

    /**
     * Adds a repository URL to this library manager.
     * <p>
     * Artifacts will be resolved using this repository when attempts to locate
     * the artifact through previously added repositories are all unsuccessful.
     *
     * @param url repository URL to add
     */
    public void addRepository(@NotNull String url) {
        String repo = requireNonNull(url, "url").endsWith("/") ? url : url + '/';
        synchronized (repositories) {
            repositories.add(repo);
        }
    }

    /**
     * Adds the Maven Central repository.
     */
    public void addMavenCentral() {
        addRepository(Repositories.MAVEN_CENTRAL);
    }

    @NotNull
    public Collection<String> resolveLibrary(@NotNull Library library) {
        Collection<String> direct = requireNonNull(library, "library").getUrls();
        if (!direct.isEmpty()) {
            return direct;
        }
        Set<String> urls = new LinkedHashSet<>();
        for (String repository : resolveRepositories(library)) {
            urls.add(repository + library.getPath());
        }
        return Collections.unmodifiableSet(urls);
    }

    private Collection<String> resolveRepositories(Library library) {
        return Stream.of(library.getRepositories(), getRepositories(), library.getFallbackRepositories())
                .flatMap(Collection::stream)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @NotNull
    public Path downloadLibrary(@NotNull Library library) {
        Path file = saveDirectory.resolve(requireNonNull(library, "library").getPath());
        if (!isIntact(file, library)) {
            fetch(library, file);
        }
        return library.hasRelocations() ? relocate(file, library.getRelocatedPath(), library.getRelocations()) : file;
    }

    public void retainOnly(@NotNull Collection<Library> libraries) {
        requireNonNull(libraries, "libraries");
        releaseRelocator();
        if (!Files.isDirectory(saveDirectory)) {
            return;
        }
        try {
            Path root = saveDirectory.toRealPath();
            Files.walkFileTree(root, new UnusedFileRemover(root, retainedIn(root, libraries)));
        } catch (IOException e) {
            logger.debug("Could not remove unused libraries from " + saveDirectory, e);
        }
    }

    private static Set<Path> retainedIn(Path root, Collection<Library> libraries) {
        Set<Path> retained = new HashSet<>();
        for (Library library : libraries) {
            retain(retained, root, library);
        }
        for (Library tool : TOOLS) {
            retain(retained, root, tool);
        }
        return retained;
    }

    private static void retain(Set<Path> retained, Path root, Library library) {
        retained.add(root.resolve(library.getPath()).normalize());
        if (library.hasRelocations()) {
            Path relocated = root.resolve(library.getRelocatedPath()).normalize();
            retained.add(relocated);
            retained.add(relocationDigest(relocated));
        }
    }

    private final class UnusedFileRemover extends SimpleFileVisitor<Path> {
        private final Path root;
        private final Set<Path> retained;

        private UnusedFileRemover(Path root, Set<Path> retained) {
            this.root = root;
            this.retained = retained;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
            if (!retained.contains(file.normalize())) {
                deleteQuietly(file);
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException failure) {
            logger.debug("Could not inspect " + file, failure);
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path directory, IOException failure) {
            if (!directory.equals(root) && isEmptyDirectory(directory)) {
                deleteQuietly(directory);
            }
            return FileVisitResult.CONTINUE;
        }
    }

    private boolean isEmptyDirectory(Path directory) {
        try (DirectoryStream<Path> children = Files.newDirectoryStream(directory)) {
            return !children.iterator().hasNext();
        } catch (IOException e) {
            logger.debug("Could not list " + directory, e);
            return false;
        }
    }

    private void deleteQuietly(Path path) {
        try {
            Files.delete(path);
        } catch (IOException e) {
            logger.debug("Could not remove the unused library file " + path, e);
        }
    }

    private boolean isIntact(Path file, Library library) {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        if (!library.hasChecksum()) {
            return true;
        }
        try {
            return Arrays.equals(ArtifactDownloader.sha256(file), library.getChecksum());
        } catch (IOException e) {
            logger.debug("Could not read " + file, e);
            return false;
        }
    }

    private void fetch(Library library, Path file) {
        Collection<String> urls = resolveLibrary(library);
        if (urls.isEmpty()) {
            throw new RuntimeException("Library '" + library + "' couldn't be resolved, add a repository");
        }
        try {
            downloader.download(library.toString(), urls, library.getChecksum(), library.getSize(), file,
                    TransferListener.NONE);
        } catch (IOException e) {
            throw new RuntimeException("Failed to download library '" + library + "': " + e.getMessage(), e);
        }
    }

    /**
     * Processes the input jar and generates an output jar with the provided
     * relocation rules applied, then returns the path to the relocated jar.
     *
     * @param in          input jar
     * @param out         output jar
     * @param relocations relocations to apply
     * @return the relocated file
     * @see RelocationHelper#relocate(Path, Path, Collection)
     */
    @NotNull
    public Path relocate(@NotNull Path in, @NotNull String out, @NotNull Collection<Relocation> relocations) {
        requireNonNull(in, "in");
        requireNonNull(out, "out");
        requireNonNull(relocations, "relocations");

        Path file = saveDirectory.resolve(out);
        Path digestFile = relocationDigest(file);
        if (isIntactRelocation(file, digestFile)) {
            return file;
        }

        try {
            Files.createDirectories(file.getParent());
            writeDurably(file, partial -> applyRelocations(in, partial, relocations));
            byte[] digest = hex(ArtifactDownloader.sha256(file)).getBytes(StandardCharsets.US_ASCII);
            writeDurably(digestFile, partial -> Files.write(partial, digest));

            logger.info("Relocations applied to " + in.getFileName());

            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    protected void applyRelocations(@NotNull Path in, @NotNull Path out, @NotNull Collection<Relocation> relocations) {
        synchronized (this) {
            if (relocator == null) {
                relocator = new RelocationHelper(this);
            }
            relocator.relocate(in, out, relocations);
        }
    }

    private void releaseRelocator() {
        RelocationHelper released;
        synchronized (this) {
            released = relocator;
            relocator = null;
        }
        if (released == null) {
            return;
        }
        try {
            released.close();
        } catch (IOException e) {
            logger.debug("Could not close the relocation tools", e);
        }
    }

    private static Path relocationDigest(Path relocated) {
        return relocated.resolveSibling(relocated.getFileName() + RELOCATION_DIGEST_SUFFIX);
    }

    private boolean isIntactRelocation(Path file, Path digestFile) {
        if (!Files.isRegularFile(file) || !Files.isRegularFile(digestFile)) {
            return false;
        }
        try {
            if (Files.size(digestFile) != RELOCATION_DIGEST_LENGTH) {
                return false;
            }
            String recorded = new String(Files.readAllBytes(digestFile), StandardCharsets.US_ASCII);
            return recorded.equals(hex(ArtifactDownloader.sha256(file)));
        } catch (IOException e) {
            logger.debug("Could not read " + file, e);
            return false;
        }
    }

    private void writeDurably(Path target, PartialWriter writer) throws IOException {
        Path partial = Files.createTempFile(target.getParent(), target.getFileName() + ".", PARTIAL_SUFFIX);
        try {
            writer.write(partial);
            AtomicFiles.forceToDisk(partial);
            AtomicFiles.moveIntoPlace(partial, target);
        } finally {
            try {
                Files.deleteIfExists(partial);
            } catch (IOException e) {
                logger.debug("Could not remove the partial file " + partial, e);
            }
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            text.append(HEX_DIGITS[(value >> 4) & 0xF]).append(HEX_DIGITS[value & 0xF]);
        }
        return text.toString();
    }

    @FunctionalInterface
    private interface PartialWriter {
        void write(Path partial) throws IOException;
    }

    /**
     * Loads a library jar into the classloader classpath. If the library jar
     * doesn't exist locally, it will be downloaded.
     * <p>
     * If the provided library has any relocations, they will be applied to
     * create a relocated jar and the relocated jar will be loaded instead.
     *
     * @param library the library to load
     * @see #downloadLibrary(Library)
     */
    public void loadLibrary(@NotNull Library library) {
        logger.info("Loading library " + library);
        addToClasspath(downloadLibrary(requireNonNull(library, "library")));
    }

    /**
     * Loads multiple libraries into the classloader classpath.
     *
     * @param libraries the libraries to load
     * @see #loadLibrary(Library)
     */
    public void loadLibraries(@NotNull Library... libraries) {
        for (Library library : libraries) {
            loadLibrary(library);
        }
    }
}
