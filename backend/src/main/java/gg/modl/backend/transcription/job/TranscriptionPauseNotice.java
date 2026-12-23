package gg.modl.backend.transcription.job;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class TranscriptionPauseNotice {
    static final String PAUSED = "Transcription is paused: {}. Reports keep their audio and wait for transcription.";
    static final String NOT_READY = "no transcription provider is ready";
    static final String BUDGET = "the report transcription budget is used up";
    static final String PROVIDER_FAILING = "the transcription provider keeps failing";
    static final String CONFIGURATION = "the transcription provider refused the connection";

    private final OperatorNotice notice;
    @Nullable
    private String announced;

    public TranscriptionPauseNotice(OperatorNotice notice) {
        this.notice = notice;
    }

    public void paused(String reason) {
        boolean first;
        synchronized (this) {
            first = !reason.equals(announced);
            announced = reason;
        }
        if (first) {
            notice.publish(PAUSED, reason);
        }
    }

    public synchronized void resumed() {
        announced = null;
    }
}
