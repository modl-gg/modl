package gg.modl.backend.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import gg.modl.backend.database.sql.JooqVersionWarning;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class CliLoggingTest {
    private final LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
    private final Logger root = context.getLogger(Logger.ROOT_LOGGER_NAME);
    private final Logger jooqVersion = context.getLogger(JooqVersionWarning.LOGGER);
    private final Level rootLevel = root.getLevel();
    private final Level jooqVersionLevel = jooqVersion.getLevel();

    @AfterEach
    void restoreLevels() {
        root.setLevel(rootLevel);
        jooqVersion.setLevel(jooqVersionLevel);
    }

    @Test
    void quietKeepsWarningsAndTurnsTheJooqVersionWarningOff() {
        CliLogging.quiet();

        assertEquals(Level.WARN, root.getEffectiveLevel());
        assertEquals(Level.OFF, jooqVersion.getEffectiveLevel());
    }
}
