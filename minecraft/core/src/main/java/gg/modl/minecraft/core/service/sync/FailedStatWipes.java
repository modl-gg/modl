package gg.modl.minecraft.core.service.sync;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

final class FailedStatWipes {
    static final int REMEMBERED_FAILURES = 1024;

    private final int capacity;
    private final Map<String, StatWipeConditions> conditionsByPunishment = new LinkedHashMap<>();

    FailedStatWipes() {
        this(REMEMBERED_FAILURES);
    }

    FailedStatWipes(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = capacity;
    }

    synchronized boolean failedUnder(String punishmentId, StatWipeConditions conditions) {
        StatWipeConditions failedUnder = conditionsByPunishment.get(punishmentId);
        return failedUnder != null && failedUnder.equals(conditions);
    }

    synchronized void recordFailure(String punishmentId, StatWipeConditions conditions) {
        conditionsByPunishment.remove(punishmentId);
        conditionsByPunishment.put(punishmentId, conditions);
        Iterator<String> oldest = conditionsByPunishment.keySet().iterator();
        while (conditionsByPunishment.size() > capacity) {
            oldest.next();
            oldest.remove();
        }
    }

    synchronized void forget(String punishmentId) {
        conditionsByPunishment.remove(punishmentId);
    }
}
