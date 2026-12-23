package gg.modl.backend.livemoderation.ingest;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class ServerChatWindow {
    public static final int LINES_PER_SERVER = 200;
    static final int LINES_BEFORE_SUBJECT_LINE = 5;
    static final int MAX_SERVERS = 256;

    private final Map<String, Deque<WindowLine>> windows = new HashMap<>();

    public synchronized void append(String server, WindowLine line) {
        Deque<WindowLine> window = windows.get(server);
        if (window == null) {
            if (windows.size() >= MAX_SERVERS) {
                return;
            }
            window = new ArrayDeque<>(LINES_PER_SERVER);
            windows.put(server, window);
        }
        if (window.size() == LINES_PER_SERVER) {
            window.pollFirst();
        }
        window.addLast(line);
    }

    public synchronized List<WindowLine> contextFor(String server, String subjectPlayerId, String subjectName, Instant until,
                                                    int maxLines, Duration maxAge) {
        Deque<WindowLine> window = windows.get(server);
        if (window == null) {
            return List.of();
        }
        Instant from = until.minus(maxAge);
        List<WindowLine> recent = window.stream()
            .filter(line -> !line.sentAt().isBefore(from) && !line.sentAt().isAfter(until))
            .toList();
        Set<String> namedBySubject = namesIn(recent, subjectPlayerId);
        String subjectKey = subjectName.toLowerCase(Locale.ROOT);
        boolean[] kept = new boolean[recent.size()];
        for (int index = 0; index < recent.size(); index++) {
            WindowLine line = recent.get(index);
            boolean bySubject = line.playerId().equals(subjectPlayerId);
            if (bySubject) {
                for (int before = Math.max(0, index - LINES_BEFORE_SUBJECT_LINE); before <= index; before++) {
                    kept[before] = true;
                }
            } else if (line.text().toLowerCase(Locale.ROOT).contains(subjectKey)
                || namedBySubject.contains(line.username().toLowerCase(Locale.ROOT))) {
                kept[index] = true;
            }
        }
        List<WindowLine> context = new ArrayList<>();
        for (int index = 0; index < recent.size(); index++) {
            if (kept[index]) {
                context.add(recent.get(index));
            }
        }
        return context.size() <= maxLines ? List.copyOf(context) : List.copyOf(context.subList(context.size() - maxLines, context.size()));
    }

    public synchronized void clear() {
        windows.clear();
    }

    private static Set<String> namesIn(List<WindowLine> lines, String subjectPlayerId) {
        Set<String> speakers = new LinkedHashSet<>();
        lines.forEach(line -> speakers.add(line.username().toLowerCase(Locale.ROOT)));
        Set<String> named = new LinkedHashSet<>();
        lines.stream()
            .filter(line -> line.playerId().equals(subjectPlayerId))
            .map(line -> line.text().toLowerCase(Locale.ROOT))
            .forEach(text -> speakers.stream().filter(text::contains).forEach(named::add));
        return named;
    }
}
