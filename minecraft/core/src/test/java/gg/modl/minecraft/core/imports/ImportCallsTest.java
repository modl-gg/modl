package gg.modl.minecraft.core.imports;

import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.ImportApi;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.response.ImportJobResponse;
import gg.modl.minecraft.core.imports.FakeImportBackend.Call;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImportCallsTest {
    private static final long A_MINUTE = Duration.ofMinutes(1).toMillis();

    private final FakeImportBackend backend = new FakeImportBackend().withJob(ImportJobs.PROCESSING);
    private final ImportCalls calls = new ImportCalls(backend, 0);
    private final ImportSignal signal = new ImportSignal();
    private final AtomicInteger requests = new AtomicInteger();

    @Test
    void temporaryFailuresAndABrokenConnectionAreTriedAgain() {
        backend.failing(Call.JOB, new ApiClientException(408, "timeout"), new ApiClientException(429, "slow down"),
                new ApiClientException(502, "bad gateway"), new PanelUnavailableException("/jobs", 503, "starting"),
                new CompletionException(new IOException("Connection reset")));

        ImportJobResponse response = calls.call(this::job, signal, A_MINUTE);

        assertEquals(ImportJobs.PROCESSING, response.getJob().getStatus());
        assertEquals(6, requests.get());
    }

    @Test
    void aMissingJobIsAFinalAnswer() {
        ApiClientException gone = new ApiClientException(404, "gone");
        backend.failing(Call.JOB, gone);

        assertSame(gone, assertThrows(ApiClientException.class, () -> calls.call(this::job, signal, A_MINUTE)));
        assertEquals(1, requests.get());
    }

    @Test
    void aBackendThatStaysAwayIsUnreachableOnceTheTimeIsUp() {
        for (int failure = 0; failure < 2; failure++) backend.failing(Call.JOB, new ApiClientException(503, "starting"));

        ImportFailure failure = assertThrows(ImportFailure.class, () -> calls.call(this::job, signal, 0));

        assertEquals("import.unreachable", failure.getMessageKey());
        assertEquals(1, requests.get());
    }

    @Test
    void aCancelledRunIsNotTriedAgain() {
        backend.failing(Call.JOB, new ApiClientException(503, "starting"));

        ImportFailure failure = assertThrows(ImportFailure.class, () -> calls.call(api -> {
            signal.set();
            return job(api);
        }, signal, A_MINUTE));

        assertEquals(ImportEnding.CANCELLED.messageKey(), failure.getMessageKey());
        assertEquals(1, requests.get());
    }

    private CompletableFuture<ImportJobResponse> job(ImportApi api) {
        requests.incrementAndGet();
        return api.getImportJob(FakeImportBackend.JOB);
    }
}
