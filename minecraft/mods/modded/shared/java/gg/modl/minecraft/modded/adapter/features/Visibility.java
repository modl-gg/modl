package gg.modl.minecraft.modded.adapter.features;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

final class Visibility {
    private final ConcurrentMap<UUID, Set<UUID>> hiddenByViewer = new ConcurrentHashMap<>();

    void hide(UUID viewer, UUID hidden) {
        hiddenByViewer.computeIfAbsent(viewer, ignored -> ConcurrentHashMap.newKeySet()).add(hidden);
    }

    boolean show(UUID viewer, UUID shown) {
        Set<UUID> hidden = hiddenByViewer.get(viewer);
        return hidden != null && hidden.remove(shown);
    }

    boolean hides(UUID viewer, UUID entity) {
        return hiddenByViewer.getOrDefault(viewer, Collections.<UUID>emptySet()).contains(entity);
    }

    boolean isHiddenFromAnyone(UUID entity) {
        for (Set<UUID> hidden : hiddenByViewer.values()) {
            if (hidden.contains(entity)) return true;
        }
        return false;
    }

    void forgetViewer(UUID viewer) {
        hiddenByViewer.remove(viewer);
    }

    void forgetHidden(UUID player) {
        for (Set<UUID> hidden : hiddenByViewer.values()) hidden.remove(player);
    }

    void clear() {
        hiddenByViewer.clear();
    }
}
