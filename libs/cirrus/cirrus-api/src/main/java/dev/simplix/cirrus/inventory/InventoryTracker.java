package dev.simplix.cirrus.inventory;

import dev.simplix.cirrus.item.CirrusBaseItemStack;
import dev.simplix.cirrus.menu.CirrusInventoryType;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.text.CirrusChatElement;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.NonNull;

public class InventoryTracker {

    public static final int FIRST_WINDOW_ID = 101;
    public static final int WINDOW_ID_COUNT = 100;

    private final Map<UUID, TrackedInventory> openWindows = new ConcurrentHashMap<>();
    private final Map<UUID, AtomicInteger> windowIdCounters = new ConcurrentHashMap<>();

    public void open(@NonNull UUID player, @NonNull TrackedInventory inventory) {
        TrackedInventory previous = openWindows.put(player, inventory);
        if (previous != null && previous != inventory) {
            previous.markClosed();
        }
    }

    public Optional<TrackedInventory> get(@NonNull UUID player, int windowId) {
        TrackedInventory current = openWindows.get(player);
        if (current == null || current.windowId() != windowId) {
            return Optional.empty();
        }
        return Optional.of(current);
    }

    public void untrack(@NonNull UUID player, int windowId) {
        openWindows.computeIfPresent(player, (key, current) -> current.windowId() == windowId ? null : current);
    }

    public void untrackAll(@NonNull UUID player) {
        TrackedInventory removed = openWindows.remove(player);
        if (removed != null) {
            removed.markClosed();
        }
        windowIdCounters.remove(player);
    }

    public List<TrackedInventory> closeAll() {
        List<TrackedInventory> closed = new ArrayList<>();
        Iterator<TrackedInventory> windows = openWindows.values().iterator();
        while (windows.hasNext()) {
            TrackedInventory window = windows.next();
            windows.remove();
            window.markClosed();
            closed.add(window);
        }
        windowIdCounters.clear();
        return closed;
    }

    public int generateWindowId(@NonNull UUID player) {
        AtomicInteger counter = windowIdCounters.computeIfAbsent(player, key -> new AtomicInteger());
        return FIRST_WINDOW_ID + Math.floorMod(counter.getAndIncrement(), WINDOW_ID_COUNT);
    }

    public static final class TrackedInventory {

        private final int windowId;
        private final CirrusInventoryType type;
        private final CirrusChatElement title;
        private final CirrusBaseItemStack[] items;
        private final DisplayedMenu displayedMenu;
        private final AtomicInteger stateId;

        public TrackedInventory(
            int windowId,
            CirrusInventoryType type,
            CirrusChatElement title,
            CirrusBaseItemStack[] items,
            DisplayedMenu displayedMenu,
            AtomicInteger stateId) {
            this.windowId = windowId;
            this.type = type;
            this.title = title;
            this.items = items;
            this.displayedMenu = displayedMenu;
            this.stateId = stateId;
        }

        public int windowId() {
            return this.windowId;
        }

        public CirrusInventoryType type() {
            return this.type;
        }

        public CirrusChatElement title() {
            return this.title;
        }

        public CirrusBaseItemStack[] items() {
            return this.items;
        }

        public CirrusBaseItemStack[] mutableItems() {
            return this.items;
        }

        public DisplayedMenu displayedMenu() {
            return this.displayedMenu;
        }

        public AtomicInteger stateId() {
            return this.stateId;
        }

        public void setItem(int slot, CirrusBaseItemStack item) {
            if (slot >= 0 && slot < items.length) {
                items[slot] = item;
            }
        }

        private void markClosed() {
            if (displayedMenu != null) {
                displayedMenu.closed().set(true);
            }
        }
    }
}
