package gg.modl.backend.embedded;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HostLogAppenderTest {
    private static final String OTHER_LOGGER = "gg.modl.backend.ticket";
    private static final String LOG_FILE = "plugins/modl/server/logs/server.log";

    private final LoggerContext context = new LoggerContext();
    private final List<String> console = new ArrayList<>();
    private final HostLogAppender appender = new HostLogAppender(
        new HostLog((level, message) -> console.add(level + " " + message)), LOG_FILE, Duration.ofHours(1));

    @BeforeEach
    void start() {
        appender.start();
    }

    @AfterEach
    void stop() {
        appender.stop();
    }

    @Test
    void onlyNoticesReachTheHostConsole() {
        log(OperatorNotice.LOGGER_NAME, Level.INFO, "Setup code: ABCD-EFGH");
        log(OTHER_LOGGER, Level.INFO, "Ticket created");
        log(OTHER_LOGGER, Level.WARN, "Slow query");

        assertThat(console).containsExactly("NOTICE Setup code: ABCD-EFGH");
    }

    @Test
    void stoppingReportsTheProblemsNoSummaryNamedYetOnce() {
        log(OTHER_LOGGER, Level.WARN, "Slow query");
        log(OTHER_LOGGER, Level.ERROR, "Failed");
        log(OTHER_LOGGER, Level.INFO, "Ticket created");

        appender.stop();
        appender.stop();

        assertThat(console).containsExactly("WARN 2 warnings/errors, see " + LOG_FILE);
    }

    @Test
    void stoppingWithoutProblemsPrintsNothing() {
        appender.stop();

        assertThat(console).isEmpty();
    }

    private void log(String logger, Level level, String message) {
        appender.doAppend(new LoggingEvent(HostLogAppenderTest.class.getName(), context.getLogger(logger), level, message, null, null));
    }
}
