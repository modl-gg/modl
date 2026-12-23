package gg.modl.backend.transcription.job;

import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DeferredReportTranscription {
    private final TranscriptionJobs jobs;
    private final ScheduledDatabaseJobs scheduled;

    @Async
    public void request(List<String> clipIds, TranscriptionRequester requestedBy, @Nullable String reporterId) {
        scheduled.run("report transcription request", () -> jobs.requestAutomatic(clipIds, requestedBy, reporterId));
    }
}
