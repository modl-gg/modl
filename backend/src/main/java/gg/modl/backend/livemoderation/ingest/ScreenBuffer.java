package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.livemoderation.screen.ScreenItem;
import gg.modl.backend.player.service.StoredChatLine;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ScreenBuffer {
    static final int MAX_LINES_PER_PART = 10;
    static final int MAX_PARTS = 500;

    private final List<PendingScreen> parts = new ArrayList<>();
    private final Map<String, PendingScreen> openParts = new HashMap<>();

    boolean add(StoredChatLine line, WindowLine windowLine, Instant receivedAt) {
        PendingScreen open = openParts.get(line.playerId());
        if (open == null || open.full()) {
            if (parts.size() == MAX_PARTS) {
                return false;
            }
            open = new PendingScreen(line, open == null ? 1 : open.part + 1);
            parts.add(open);
            openParts.put(line.playerId(), open);
        }
        open.add(windowLine, receivedAt);
        return true;
    }

    boolean isEmpty() {
        return parts.isEmpty();
    }

    List<PendingScreen> parts() {
        return List.copyOf(parts);
    }

    void clear() {
        parts.clear();
        openParts.clear();
    }

    static final class PendingScreen {
        private final StoredChatLine first;
        private final int part;
        private final List<WindowLine> lines = new ArrayList<>();
        private Instant lastReceivedAt = Instant.EPOCH;

        private PendingScreen(StoredChatLine first, int part) {
            this.first = first;
            this.part = part;
        }

        private boolean full() {
            return lines.size() == MAX_LINES_PER_PART;
        }

        private void add(WindowLine line, Instant receivedAt) {
            lines.add(line);
            lastReceivedAt = receivedAt;
        }

        String key() {
            return first.playerId() + "#" + part;
        }

        ScreenItem item() {
            return new ScreenItem(key(), lines.stream().map(WindowLine::text).toList());
        }

        StoredChatLine first() {
            return first;
        }

        WindowLine lastLine() {
            return lines.getLast();
        }

        Instant lastReceivedAt() {
            return lastReceivedAt;
        }
    }
}
