package gg.modl.minecraft.features.statwipe;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class StatWipeLedger {
    static final int REMEMBERED_WIPES = 1024;

    private final int capacity;
    private final Map<String, Set<String>> succeeded = new LinkedHashMap<>();

    StatWipeLedger() {
        this(REMEMBERED_WIPES);
    }

    StatWipeLedger(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = capacity;
    }

    synchronized Set<String> succeededCommands(String punishmentId) {
        Set<String> commands = succeeded.get(punishmentId);
        return commands == null ? Collections.emptySet() : new HashSet<>(commands);
    }

    synchronized void recordSuccess(String punishmentId, String commandTemplate) {
        Set<String> commands = succeeded.remove(punishmentId);
        if (commands == null) commands = new HashSet<>();
        commands.add(commandTemplate);
        succeeded.put(punishmentId, commands);
        while (succeeded.size() > capacity) {
            succeeded.remove(succeeded.keySet().iterator().next());
        }
    }
}
