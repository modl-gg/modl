package dev.simplix.cirrus.inventory;

import dev.simplix.cirrus.item.CirrusBaseItemStack;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.menu.CirrusInventoryType;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.menus.SimpleMenu;
import dev.simplix.cirrus.text.CirrusChatElement;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryTrackerTest {

    private static final UUID PLAYER = UUID.fromString("44444444-4444-4444-4444-444444444444");

    @Test
    void slotWritesOnAnOpenWindowAreReadBackUntilItIsUntracked() {
        InventoryTracker tracker = new InventoryTracker();
        InventoryTracker.TrackedInventory window = window(tracker.generateWindowId(PLAYER), displayedMenu(1L));
        tracker.open(PLAYER, window);
        CirrusItem stone = new CirrusItem(CirrusItemType.STONE);
        CirrusItem barrier = new CirrusItem(CirrusItemType.BARRIER);

        tracker.get(PLAYER, window.windowId()).orElseThrow(AssertionError::new).setItem(4, stone);
        tracker.get(PLAYER, window.windowId()).orElseThrow(AssertionError::new).mutableItems()[5] = barrier;
        window.setItem(-1, barrier);
        window.setItem(CirrusInventoryType.GENERIC_9X2.size(), barrier);

        CirrusBaseItemStack[] items = tracker.get(PLAYER, window.windowId()).orElseThrow(AssertionError::new).items();
        assertSame(stone, items[4]);
        assertSame(barrier, items[5]);
        assertEquals(2, Arrays.stream(items).filter(Objects::nonNull).count());

        tracker.untrack(PLAYER, window.windowId());

        assertFalse(tracker.get(PLAYER, window.windowId()).isPresent());
    }

    @Test
    void openingASecondWindowSupersedesTheFirst() {
        InventoryTracker tracker = new InventoryTracker();
        DisplayedMenu firstMenu = displayedMenu(1L);
        DisplayedMenu secondMenu = displayedMenu(2L);
        InventoryTracker.TrackedInventory first = window(tracker.generateWindowId(PLAYER), firstMenu);
        InventoryTracker.TrackedInventory second = window(tracker.generateWindowId(PLAYER), secondMenu);

        tracker.open(PLAYER, first);
        tracker.open(PLAYER, second);

        assertFalse(tracker.get(PLAYER, first.windowId()).isPresent());
        assertTrue(firstMenu.closed().get());
        assertSame(second, tracker.get(PLAYER, second.windowId()).orElseThrow(AssertionError::new));
        assertFalse(secondMenu.closed().get());
    }

    @Test
    void untrackingASupersededWindowKeepsTheCurrentWindow() {
        InventoryTracker tracker = new InventoryTracker();
        InventoryTracker.TrackedInventory first = window(tracker.generateWindowId(PLAYER), displayedMenu(1L));
        InventoryTracker.TrackedInventory second = window(tracker.generateWindowId(PLAYER), displayedMenu(2L));
        tracker.open(PLAYER, first);
        tracker.open(PLAYER, second);

        tracker.untrack(PLAYER, first.windowId());

        assertSame(second, tracker.get(PLAYER, second.windowId()).orElseThrow(AssertionError::new));
    }

    @Test
    void windowIdsStayInTheirRangeAndChangeOnEveryOpen() {
        InventoryTracker tracker = new InventoryTracker();
        int previous = tracker.generateWindowId(PLAYER);
        for (int open = 0; open < InventoryTracker.WINDOW_ID_COUNT * 2; open++) {
            int windowId = tracker.generateWindowId(PLAYER);
            assertTrue(windowId >= InventoryTracker.FIRST_WINDOW_ID);
            assertTrue(windowId < InventoryTracker.FIRST_WINDOW_ID + InventoryTracker.WINDOW_ID_COUNT);
            assertNotEquals(previous, windowId);
            previous = windowId;
        }
    }

    @Test
    void closingAllWindowsClosesTheirMenus() {
        InventoryTracker tracker = new InventoryTracker();
        DisplayedMenu menu = displayedMenu(1L);
        InventoryTracker.TrackedInventory window = window(tracker.generateWindowId(PLAYER), menu);
        tracker.open(PLAYER, window);

        assertEquals(1, tracker.closeAll().size());

        assertTrue(menu.closed().get());
        assertFalse(tracker.get(PLAYER, window.windowId()).isPresent());
    }

    private static InventoryTracker.TrackedInventory window(int windowId, DisplayedMenu menu) {
        return new InventoryTracker.TrackedInventory(
            windowId,
            CirrusInventoryType.GENERIC_9X2,
            CirrusChatElement.empty(),
            new CirrusBaseItemStack[CirrusInventoryType.GENERIC_9X2.size()],
            menu,
            new AtomicInteger()
        );
    }

    private static DisplayedMenu displayedMenu(long id) {
        return new DisplayedMenu(new SimpleMenu(), 0, null, null, id, new AtomicBoolean());
    }
}
