package gg.modl.backend.support.sql;

import gg.modl.backend.database.DatabaseDialect;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

final class ExternalDatabases {
    private static final String FILE = "external-databases.txt";
    private static final int COLUMNS = 3;
    private static final int NAME = 0;

    private ExternalDatabases() {
    }

    static List<DialectTarget> read() {
        try (InputStream file = ExternalDatabases.class.getResourceAsStream(FILE)) {
            if (file == null) {
                throw new IllegalStateException(FILE + " is missing from the test resources");
            }
            return new String(file.readAllBytes(), StandardCharsets.UTF_8).lines().map(ExternalDatabases::parse).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + FILE, e);
        }
    }

    private static DialectTarget parse(String line) {
        String[] columns = line.split(" ", -1);
        if (columns.length != COLUMNS) {
            throw new IllegalStateException(FILE + " must list '<name> <task suffix> <image>', not '" + line + "'");
        }
        String name = columns[NAME];
        String engine = name.substring(0, name.indexOf('-'));
        return new DialectTarget(name, DatabaseDialect.valueOf(engine.toUpperCase(Locale.ROOT)));
    }
}
