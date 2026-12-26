package gg.modl.backend.livemoderation;

import java.time.Clock;
import org.springframework.stereotype.Component;

@Component
public class LiveStats {
    static final int HOURS = 24 * 7;

    private final HourlyCounts<Counter> counts;

    public LiveStats(Clock clock) {
        this.counts = new HourlyCounts<>(clock, HOURS);
    }

    public synchronized void add(Counter counter, long amount) {
        if (amount > 0) {
            counts.add(counter, amount);
        }
    }

    public synchronized long lastHour(Counter counter) {
        long hour = counts.currentHour();
        return Math.round(counts.at(hour, counter) + counts.at(hour - 1, counter) * (1.0 - counts.elapsedShareOfHour()));
    }

    public synchronized Window measured(Counter counter) {
        return new Window(counts.total(counter), counts.measuredHours());
    }

    public enum Counter {
        LINES,
        SCREENED_LINES,
        SCREENED_TOKENS,
        ESCALATIONS,
        ESCALATION_INPUT_TOKENS,
        ESCALATION_OUTPUT_TOKENS,
        DROPPED_LINES,
        FLAGS,
        VOICE_SPEECH_MS,
        VOICE_TRANSCRIBED_MS,
        VOICE_BILLED_SECONDS,
        DROPPED_SEGMENTS,
        DISRUPTIVE_MICROPHONES
    }

    public record Window(long total, int hours) {
        public long perDay() {
            return hours <= 0 ? 0 : total * 24 / hours;
        }
    }
}
