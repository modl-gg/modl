package gg.modl.backend.livemoderation;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.livemoderation.outcome.Readiness;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class LiveModerationNotices {
    static final String LIMITED = "Live moderation is limited: {} budget at 90%. Only reports are analyzed until {}.";
    static final String PAUSED = "Live moderation paused escalations: budget used up until {}. Flags are counted, not ticketed.";
    static final String DROPPED = "Live moderation dropped {} chat lines in the last minute: the queue is full.";
    static final String SCREENING_LIMITED = "Live moderation screening is at its daily limit until {}. Only rules apply.";
    static final String TICKET_LIMIT = "Live moderation reached its daily AutoMod ticket limit ({}).";
    static final String DEMOTED = "Live moderation demoted {} to flag: {}.";
    static final String VOICE_BEHIND = "Live voice moderation fell back to watched players: transcription is behind.";
    static final String LOW_AGREEMENT = "agreement fell below 90%";
    static final String TOO_FEW_DECIDED = "fewer than 50 episodes were decided in the last 30 days with the current rules and models";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);
    private static final int MAX_REMEMBERED = 256;

    private final OperatorNotice notice;
    private final Clock clock;
    private final Set<String> printed = new HashSet<>();
    private boolean overloaded;

    public LiveModerationNotices(OperatorNotice notice, Clock clock) {
        this.notice = notice;
        this.clock = clock;
    }

    public void limited(String pool, Instant until) {
        once("limited:" + until, LIMITED, pool, time(until));
    }

    public void paused(Instant until) {
        once("paused:" + until, PAUSED, time(until));
    }

    public synchronized void droppedInLastMinute(long lines) {
        if (lines <= 0) {
            overloaded = false;
            return;
        }
        if (!overloaded) {
            overloaded = true;
            notice.publish(DROPPED, lines);
        }
    }

    public void screeningLimited(Instant until) {
        once("screening:" + until, SCREENING_LIMITED, time(until));
    }

    public void ticketLimit(int limit) {
        once("tickets:" + LocalDate.now(clock), TICKET_LIMIT, limit);
    }

    public void voiceBehind() {
        once("voice:" + LocalDate.now(clock), VOICE_BEHIND);
    }

    public void demoted(String outcome, String reason) {
        notice.publish(DEMOTED, outcome, reason);
    }

    public static String demotionReason(Readiness.Shortfall shortfall) {
        return switch (shortfall) {
            case TOO_FEW_DECIDED -> TOO_FEW_DECIDED;
            case LOW_AGREEMENT, NONE -> LOW_AGREEMENT;
        };
    }

    private synchronized void once(String key, String message, Object... arguments) {
        if (printed.size() >= MAX_REMEMBERED) {
            printed.clear();
        }
        if (printed.add(key)) {
            notice.publish(message, arguments);
        }
    }

    private String time(Instant instant) {
        return TIME.format(instant.atZone(ZoneId.systemDefault()));
    }
}
