package gg.modl.minecraft.core.embedded;

import org.junit.jupiter.api.Test;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostFaultTest {
    @Test
    void aDatabaseThatIsAwayOrRefusesTheSignInIsTheHostsFault() {
        assertTrue(startFailedBecauseOf(new SQLException("Communications link failure", "08S01")));
        assertTrue(startFailedBecauseOf(new SQLException("password authentication failed", "28P01")));
        assertTrue(startFailedBecauseOf(new SQLException("the database system is starting up", "57P03")));
        assertTrue(startFailedBecauseOf(new SQLException("too many clients already", "53300")));
        assertTrue(startFailedBecauseOf(new SQLException("no state", new ConnectException("Connection refused"))));
        assertTrue(startFailedBecauseOf(new UnknownHostException("db.example.com")));
    }

    @Test
    void aFailureOfTheVersionItselfIsNot() {
        assertFalse(startFailedBecauseOf(new SQLException("Duplicate column name", "42S21")));
        assertFalse(startFailedBecauseOf(new SQLException("no state")));
        assertFalse(startFailedBecauseOf(new IllegalArgumentException("broken")));
        assertFalse(new EmbeddedServerException("The built-in panel failed to start.").causedByTheHost());
    }

    private static boolean startFailedBecauseOf(Exception cause) {
        return new EmbeddedServerException("The built-in panel failed to start.",
                new IllegalStateException("The modl server failed to start", new RuntimeException(cause))).causedByTheHost();
    }
}
