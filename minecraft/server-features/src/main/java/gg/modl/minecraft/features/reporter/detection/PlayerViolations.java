package gg.modl.minecraft.features.reporter.detection;

import lombok.Value;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class PlayerViolations {
    static final int MAX_RECORDS = 200;
    static final int MAX_CHECKS = 128;
    private static final long RECORD_LIFETIME_MS = TimeUnit.MINUTES.toMillis(ViolationWindow.MINUTES);

    private final Deque<ViolationRecord> records = new ArrayDeque<>();
    private final Map<Check, ViolationWindow> windows = new LinkedHashMap<Check, ViolationWindow>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Check, ViolationWindow> eldest) {
            return size() > MAX_CHECKS;
        }
    };

    synchronized void add(ViolationRecord violation) {
        records.addLast(violation);
        if (records.size() > MAX_RECORDS) records.removeFirst();
        windows.computeIfAbsent(Check.of(violation.getSource(), violation.getCheckName()), check -> new ViolationWindow())
                .add(violation.getTimestamp());
    }

    synchronized List<ViolationRecord> records() {
        return new ArrayList<>(records);
    }

    synchronized int count(DetectionSource source, String checkName, long now) {
        ViolationWindow window = windows.get(Check.of(source, checkName));
        return window == null ? 0 : window.count(now);
    }

    synchronized void dropExpired(long now) {
        records.removeIf(violation -> violation.getTimestamp() <= now - RECORD_LIFETIME_MS);
        windows.values().removeIf(window -> window.count(now) == 0);
    }

    synchronized boolean isEmpty() {
        return records.isEmpty() && windows.isEmpty();
    }

    @Value
    private static class Check {
        DetectionSource source;
        String name;

        static Check of(DetectionSource source, String checkName) {
            return new Check(source, checkName.toLowerCase(Locale.ROOT));
        }
    }
}
