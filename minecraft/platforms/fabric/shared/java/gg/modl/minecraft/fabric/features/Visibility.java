package gg.modl.minecraft.fabric.features;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

    void forgetViewer(UUID viewer) {
        hiddenByViewer.remove(viewer);
    }

    void forgetHidden(UUID player) {
        for (Set<UUID> hidden : hiddenByViewer.values()) hidden.remove(player);
    }

    List<UUID> viewersHiding(UUID player) {
        List<UUID> viewers = new ArrayList<>();
        hiddenByViewer.forEach((viewer, hidden) -> {
            if (hidden.contains(player)) viewers.add(viewer);
        });
        return viewers;
    }

    void clear() {
        hiddenByViewer.clear();
    }
}
