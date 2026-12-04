package gg.modl.backend.database;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DatabaseDialectTest {
    @ParameterizedTest
    @CsvSource({
        "jdbc:mysql://db.example.com/modl, MYSQL",
        "JDBC:MariaDB://db.example.com/modl, MARIADB",
        "jdbc:postgresql://db.example.com/modl, POSTGRESQL"
    })
    void anExternalUrlIsRecognizedByItsScheme(String url, DatabaseDialect expected) {
        assertEquals(Optional.of(expected), DatabaseDialect.recognize(url));
        assertEquals(expected, DatabaseDialect.ofUrl(url));
    }

    @Test
    void noUrlIsTheBuiltInDatabase() {
        assertEquals(Optional.of(DatabaseDialect.SQLITE), DatabaseDialect.recognize(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"jdbc:sqlite:/data/modl.db", "jdbc:sqlserver://db.example.com", "mysql://db.example.com/modl"})
    void anUnsupportedUrlIsNotRecognized(String url) {
        assertEquals(Optional.empty(), DatabaseDialect.recognize(url));
        assertThrows(IllegalArgumentException.class, () -> DatabaseDialect.ofUrl(url));
    }
}
