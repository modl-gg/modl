package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ThrowablesTest {
    @Test
    void aFailureIsDescribedByItsMessage() {
        assertEquals("Connection refused", Throwables.describe(new IOException("Connection refused")));
    }

    @Test
    void aFailureWithoutAMessageIsDescribedByItsType() {
        assertEquals("IllegalStateException", Throwables.describe(new IllegalStateException()));
        assertEquals("IllegalStateException", Throwables.describe(new IllegalStateException("  ")));
    }

    @Test
    void aMissingClassNamesWhatHappenedAndNotOnlyTheClass() {
        assertEquals("NoClassDefFoundError: com/google/gson/Gson",
                Throwables.describe(new NoClassDefFoundError("com/google/gson/Gson")));
        assertEquals("NoClassDefFoundError", Throwables.describe(new NoClassDefFoundError()));
    }

    @Test
    void theRootCauseLooksThroughTheWrappersOfFuturesOnly() {
        IOException cause = new IOException("Connection refused", new IllegalStateException("deeper"));

        assertSame(cause, Throwables.rootCause(new CompletionException(new ExecutionException(cause))));
    }
}
