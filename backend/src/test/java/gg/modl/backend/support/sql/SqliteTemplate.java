package gg.modl.backend.support.sql;

import gg.modl.backend.backup.FileTrees;
import gg.modl.backend.database.DataDirectoryProperties;
import gg.modl.backend.database.unit.WriteAttemptHook;
import gg.modl.backend.infrastructure.disk.DurableFiles;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import org.jspecify.annotations.Nullable;

final class SqliteTemplate {
    static final SqliteTemplate MIGRATED = new SqliteTemplate(SqliteTemplate::migrate);

    private static final String DATABASE_FILE = "modl.db";
    private static final String WRITE_AHEAD_LOG = DATABASE_FILE + "-wal";

    private final Source source;
    private byte @Nullable [] content;

    SqliteTemplate(Source source) {
        this.source = source;
    }

    void copyInto(Path dataDirectory) {
        Path directory = new DataDirectoryProperties(dataDirectory.toString()).database();
        Path file = directory.resolve(DATABASE_FILE);
        if (Files.exists(file)) {
            return;
        }
        try {
            DurableFiles.createOwnerOnlyDirectories(directory);
            Files.write(file, content(), StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not copy the SQLite template to " + file, e);
        }
    }

    private synchronized byte[] content() {
        byte[] built = content;
        if (built == null) {
            built = readOnItsOwnThread();
            content = built;
        }
        return built;
    }

    private byte[] readOnItsOwnThread() {
        FutureTask<byte[]> build = new FutureTask<>(source::read);
        Thread thread = Thread.ofPlatform().name("modl-sqlite-template").daemon().unstarted(build);
        thread.setContextClassLoader(SqliteTemplate.class.getClassLoader());
        thread.start();
        try {
            return build.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while building the SQLite template", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Could not build the SQLite template", e);
        }
    }

    private static byte[] migrate() throws IOException {
        Path dataDirectory = Files.createTempDirectory("modl-sqlite-template-");
        try {
            SqlTestDatabase.start(TestDialects.SQLITE, dataDirectory, TestDialects.freshDatabase(TestDialects.SQLITE),
                WriteAttemptHook.NONE).close();
            Path directory = new DataDirectoryProperties(dataDirectory.toString()).database();
            Path log = directory.resolve(WRITE_AHEAD_LOG);
            if (Files.exists(log) && Files.size(log) > 0) {
                throw new IllegalStateException("The SQLite template left changes in " + log + ", so its database file is incomplete");
            }
            return Files.readAllBytes(directory.resolve(DATABASE_FILE));
        } finally {
            FileTrees.deleteRecursively(dataDirectory);
        }
    }

    @FunctionalInterface
    interface Source {
        byte[] read() throws IOException;
    }
}
