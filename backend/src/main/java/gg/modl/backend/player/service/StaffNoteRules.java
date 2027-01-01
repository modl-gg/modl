package gg.modl.backend.player.service;

import com.github.benmanes.caffeine.cache.Cache;
import gg.modl.backend.database.text.VisibleText;
import gg.modl.backend.infrastructure.exception.TooManyRequestsException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.util.Caches;
import gg.modl.backend.player.settings.StaffNoteSettingsService;
import gg.modl.backend.server.data.Server;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StaffNoteRules {
    public static final String TEXT_REQUIRED = "PLAYER_NOTE_TEXT_REQUIRED";
    public static final String LIMIT_REACHED = "STAFF_NOTE_LIMIT_REACHED";
    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int MOST_STAFF = 10_000;

    private final StaffNoteSettingsService settings;
    private final Clock clock;
    private final Cache<String, Deque<Instant>> written = Caches.newBuilder()
        .maximumSize(MOST_STAFF)
        .expireAfterAccess(WINDOW)
        .build();

    void requireText(String text) {
        if (!VisibleText.isIn(text)) {
            throw new ValidationException("A note needs a text", TEXT_REQUIRED);
        }
    }

    void countAgainstLimit(Server server, String staff) {
        int perMinute = settings.get(server).getNotesPerMinute();
        Deque<Instant> notes = written.get(staff, ignored -> new ArrayDeque<>());
        synchronized (notes) {
            Instant now = clock.instant();
            while (!notes.isEmpty() && !notes.getFirst().plus(WINDOW).isAfter(now)) {
                notes.removeFirst();
            }
            if (notes.size() >= perMinute) {
                throw new TooManyRequestsException("You can write at most " + perMinute + " notes and warnings a minute",
                    LIMIT_REACHED, Duration.between(now, notes.getFirst().plus(WINDOW)).plusSeconds(1));
            }
            notes.addLast(now);
        }
    }
}
