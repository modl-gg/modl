package gg.modl.minecraft.core.network.link;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

interface PlacementObserver {
    PlacementObserver NONE = new PlacementObserver() {
        @Override
        public void changed(Map<UUID, String> moved, Collection<UUID> left, long nowMs) {
        }

        @Override
        public void replaced(Map<UUID, String> online, long nowMs) {
        }
    };

    void changed(Map<UUID, String> moved, Collection<UUID> left, long nowMs);

    void replaced(Map<UUID, String> online, long nowMs);
}
