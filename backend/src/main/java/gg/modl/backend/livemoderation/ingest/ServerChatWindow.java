package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.livemoderation.RecentlyUsed;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class ServerChatWindow {
    public static final int LINES_PER_SERVER = 200;
    static final int LINES_BEFORE_SUBJECT_LINE = 5;
    static final int MAX_SERVERS = 256;
    private static final Pattern NOT_NAME = Pattern.compile("[^a-z0-9_.*+]+");
    private static final Pattern TRAILING_DOTS = Pattern.compile("\\.+$");

    private final Map<String, Deque<HeardLine>> windows = RecentlyUsed.atMost(MAX_SERVERS);

    public synchronized void append(String server, WindowLine line, Instant receivedAt) {
        Deque<HeardLine> window = windows.computeIfAbsent(server, ignored -> new ArrayDeque<>());
        if (window.size() == LINES_PER_SERVER) {
            window.pollFirst();
        }
        window.addLast(new HeardLine(line, receivedAt));
    }

    public synchronized List<WindowLine> contextFor(String server, String subjectPlayerId, String subjectName, Instant until,
                                                    int maxLines, Duration maxAge) {
        Deque<HeardLine> window = windows.get(server);
        if (window == null) {
            return List.of();
        }
        Instant from = until.minus(maxAge);
        List<WindowLine> recent = window.stream()
            .filter(heard -> !heard.receivedAt().isBefore(from) && !heard.receivedAt().isAfter(until))
            .map(HeardLine::line)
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
            } else if (wordsOf(line.text()).contains(subjectKey)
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
        Set<String> spoken = new HashSet<>();
        lines.stream()
            .filter(line -> line.playerId().equals(subjectPlayerId))
            .forEach(line -> spoken.addAll(wordsOf(line.text())));
        Set<String> named = new LinkedHashSet<>();
        lines.stream()
            .map(line -> line.username().toLowerCase(Locale.ROOT))
            .filter(spoken::contains)
            .forEach(named::add);
        return named;
    }

    private static Set<String> wordsOf(String text) {
        Set<String> words = new HashSet<>();
        for (String word : NOT_NAME.split(text.toLowerCase(Locale.ROOT))) {
            if (!word.isEmpty()) {
                words.add(word);
                words.add(TRAILING_DOTS.matcher(word).replaceAll(""));
            }
        }
        return words;
    }

    private record HeardLine(WindowLine line, Instant receivedAt) {
    }
}
