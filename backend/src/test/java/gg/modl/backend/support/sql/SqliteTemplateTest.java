package gg.modl.backend.support.sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import gg.modl.backend.database.sql.DatabaseMigration;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteTemplateTest {
    private static final byte[] CONTENT = "template".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path directory;

    @Test
    void aCopyStartsLikeADatabaseThatMigratedItself() {
        try (SqlTestDatabase copied = SqlTestDatabase.start(TestDialects.SQLITE, directory.resolve("copied"));
             SqlTestDatabase migrated = SqlTestDatabase.startUnmigrated(TestDialects.SQLITE, directory.resolve("migrated"))) {
            assertThat(schema(copied)).isNotEmpty().isEqualTo(schema(migrated));
            assertThat(migrationVersion(copied)).isEqualTo(migrationVersion(migrated));
            assertThat(pragma(copied, "auto_vacuum")).isEqualTo(pragma(migrated, "auto_vacuum"));
            assertThat(pragma(copied, "journal_mode")).isEqualTo(pragma(migrated, "journal_mode"));
        }
    }

    @Test
    void aDatabaseThatExistsIsLeftAlone() throws IOException {
        Path file = databaseFile();
        Files.createDirectories(file.getParent());
        Files.writeString(file, "operator data");

        new SqliteTemplate(() -> CONTENT).copyInto(directory);

        assertThat(file).hasContent("operator data");
    }

    @Test
    void aTemplateIsReadOnceAndAFailedReadIsTriedAgain() throws IOException {
        AtomicInteger reads = new AtomicInteger();
        SqliteTemplate template = new SqliteTemplate(() -> {
            if (reads.incrementAndGet() == 1) {
                throw new IOException("deliberate failure");
            }
            return CONTENT;
        });

        assertThatThrownBy(() -> template.copyInto(directory)).hasStackTraceContaining("deliberate failure");
        assertThat(databaseFile()).doesNotExist();

        template.copyInto(directory);
        assertThat(databaseFile()).hasBinaryContent(CONTENT);
        Files.delete(databaseFile());
        template.copyInto(directory);
        assertThat(databaseFile()).hasBinaryContent(CONTENT);
        assertThat(reads).hasValue(2);
    }

    @Test
    void theTemplateIsReadOutsideTheThreadOfTheTestThatNeedsItFirst() {
        Thread[] reader = new Thread[1];

        new SqliteTemplate(() -> {
            reader[0] = Thread.currentThread();
            return CONTENT;
        }).copyInto(directory);

        assertThat(reader[0]).isNotNull().isNotSameAs(Thread.currentThread());
    }

    private Path databaseFile() {
        return directory.resolve("database").resolve("modl.db");
    }

    private static List<String> schema(SqlTestDatabase database) {
        return database.dsl().fetch("SELECT sql FROM sqlite_schema WHERE sql IS NOT NULL ORDER BY type, name")
            .getValues(0, String.class);
    }

    private static String migrationVersion(SqlTestDatabase database) {
        return database.bean(DatabaseMigration.class).schemaVersion();
    }

    private static String pragma(SqlTestDatabase database, String name) {
        return database.dsl().fetchSingle("PRAGMA " + name).get(0, String.class);
    }
}
