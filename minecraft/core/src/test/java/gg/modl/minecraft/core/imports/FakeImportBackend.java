package gg.modl.minecraft.core.imports;

import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.ImportApi;
import gg.modl.minecraft.api.http.request.EndImportJobRequest;
import gg.modl.minecraft.api.http.request.ExportProgressRequest;
import gg.modl.minecraft.api.http.request.StartImportJobRequest;
import gg.modl.minecraft.api.http.response.ImportJob;
import gg.modl.minecraft.api.http.response.ImportJobResponse;
import gg.modl.minecraft.api.http.response.ImportStatusResponse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

final class FakeImportBackend implements ImportBackend, ImportApi {
    static final String JOB = "0123456789abcdef";
    static final int CONFLICT = 409;

    private static final int ACCEPTED = 202;
    private static final long MAX_BYTES = 1024 * 1024;
    private static final int IP_HISTORY_DAYS = 365;

    private final List<StartImportJobRequest> starts = new CopyOnWriteArrayList<>();
    private final List<EndImportJobRequest> ends = new CopyOnWriteArrayList<>();
    private final List<byte[]> uploads = new CopyOnWriteArrayList<>();
    private final Map<Call, Queue<Throwable>> failures = new EnumMap<>(Call.class);
    private final Queue<String> jobStatusAfterBrokenTransfer = new ConcurrentLinkedQueue<>();
    private volatile String status;
    private volatile String statusAfterAttempt;
    private volatile String endReason;
    private volatile int answer = ACCEPTED;
    private volatile ApiClientException startRefusal;
    private volatile ApiClientException statusRefusal;
    private volatile long maxBytes = MAX_BYTES;
    private volatile Runnable beforeUpload = () -> { };

    FakeImportBackend() {
        for (Call call : Call.values()) failures.put(call, new ConcurrentLinkedQueue<>());
    }

    FakeImportBackend failing(Call call, Throwable... next) {
        Collections.addAll(failures.get(call), next);
        return this;
    }

    FakeImportBackend breakingTransfers(int count, String jobStatusAfterwards) {
        for (int transfer = 0; transfer < count; transfer++) jobStatusAfterBrokenTransfer.add(jobStatusAfterwards);
        return this;
    }

    FakeImportBackend beforeEachUpload(Runnable action) {
        beforeUpload = action;
        return this;
    }

    FakeImportBackend limitingUploadsTo(long bytes) {
        maxBytes = bytes;
        return this;
    }

    FakeImportBackend refusingStatusWith(String code) {
        statusRefusal = new ApiClientException(CONFLICT, "refused", code);
        return this;
    }

    FakeImportBackend withJob(String jobStatus) {
        status = jobStatus;
        return this;
    }

    FakeImportBackend answering(int httpStatus, String jobStatusAfterwards) {
        answer = httpStatus;
        statusAfterAttempt = jobStatusAfterwards;
        return this;
    }

    FakeImportBackend refusingStartsWith(String code) {
        startRefusal = new ApiClientException(CONFLICT, "refused", code);
        return this;
    }

    List<StartImportJobRequest> starts() {
        return starts;
    }

    List<EndImportJobRequest> ends() {
        return ends;
    }

    List<byte[]> uploads() {
        return uploads;
    }

    @Override
    public ImportApi api() {
        return this;
    }

    @Override
    public ImportFileUpload newUpload() {
        return new ImportFileUpload() {
            @Override
            public int send(String jobId, Path file) throws IOException {
                beforeUpload.run();
                uploads.add(Files.readAllBytes(file));
                String statusAfterBreak = jobStatusAfterBrokenTransfer.poll();
                if (statusAfterBreak != null) {
                    status = statusAfterBreak;
                    throw new IOException("Broken pipe");
                }
                if (statusAfterAttempt != null) {
                    status = statusAfterAttempt;
                } else if (answer == ACCEPTED) {
                    status = ImportJobs.COMPLETED;
                }
                return answer;
            }

            @Override
            public boolean isStalled() {
                return false;
            }

            @Override
            public void abort() {
            }
        };
    }

    @Override
    public CompletableFuture<ImportJobResponse> startImport(StartImportJobRequest request) {
        starts.add(request);
        if (startRefusal != null) {
            CompletableFuture<ImportJobResponse> refused = new CompletableFuture<>();
            refused.completeExceptionally(startRefusal);
            return refused;
        }
        return answer(Call.START, () -> {
            status = ImportJobs.BUILDING;
            return response();
        });
    }

    @Override
    public CompletableFuture<ImportStatusResponse> getImportStatus() {
        if (statusRefusal != null) {
            CompletableFuture<ImportStatusResponse> refused = new CompletableFuture<>();
            refused.completeExceptionally(statusRefusal);
            return refused;
        }
        return answer(Call.STATUS, () -> new ImportStatusResponse(status == null ? null : job(), true, maxBytes, IP_HISTORY_DAYS, null));
    }

    @Override
    public CompletableFuture<ImportJobResponse> getImportJob(String jobId) {
        return answer(Call.JOB, this::response);
    }

    @Override
    public CompletableFuture<ImportJobResponse> reportExportProgress(String jobId, ExportProgressRequest request) {
        return answer(Call.PROGRESS, () -> {
            if (ImportJobs.BUILDING.equals(status) && request.getPhase().endsWith("UPLOADING")) status = ImportJobs.UPLOADING;
            return response();
        });
    }

    @Override
    public CompletableFuture<ImportJobResponse> endImport(String jobId, EndImportJobRequest request) {
        ends.add(request);
        return answer(Call.END, () -> {
            if (!ImportJobs.PROCESSING.equals(status) && !ImportJobs.COMPLETED.equals(status)) {
                status = ImportJobs.FAILED;
                endReason = request.getReason();
            }
            return response();
        });
    }

    private <T> CompletableFuture<T> answer(Call call, Supplier<T> response) {
        Throwable failure = failures.get(call).poll();
        if (failure == null) return CompletableFuture.completedFuture(response.get());
        CompletableFuture<T> failed = new CompletableFuture<>();
        failed.completeExceptionally(failure);
        return failed;
    }

    private ImportJobResponse response() {
        return new ImportJobResponse(job(), maxBytes);
    }

    private ImportJob job() {
        return ImportJob.builder().id(JOB).status(status).endReason(endReason).build();
    }

    enum Call {
        START,
        STATUS,
        JOB,
        PROGRESS,
        END
    }
}
