package gg.modl.minecraft.core.login;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VerdictDeadlineTest {
    private static final long WAIT_SECONDS = 10;

    @Test
    void aVerdictInTimeIsPassedOn() throws Exception {
        LoginVerdict verdict = LoginVerdict.admitted();

        assertSame(verdict, new VerdictDeadline().enforceOn(CompletableFuture.completedFuture(verdict)).get(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @Test
    void aVerdictThatNeverComesFailsAndIsGivenUp() {
        CompletableFuture<LoginVerdict> check = new CompletableFuture<>();

        CompletableFuture<LoginVerdict> decided = new VerdictDeadline(50).enforceOn(check);

        ExecutionException failure = assertThrows(ExecutionException.class, () -> decided.get(WAIT_SECONDS, TimeUnit.SECONDS));
        assertInstanceOf(TimeoutException.class, failure.getCause());
        assertThrows(Exception.class, () -> check.get(WAIT_SECONDS, TimeUnit.SECONDS));
        assertTrue(check.isCancelled());
    }
}
