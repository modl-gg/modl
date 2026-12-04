package dev.simplix.cirrus.schematic;

import dev.simplix.cirrus.actionhandler.ActionHandler;
import dev.simplix.cirrus.item.CirrusBaseItemStack;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.menu.CirrusInventoryType;
import dev.simplix.cirrus.menu.MenuElement;
import dev.simplix.cirrus.model.BusinessItemMap;
import dev.simplix.cirrus.model.MenuContent;
import dev.simplix.cirrus.model.SimpleSound;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface MenuSchematic {

    /**
     * Returns a business-item with the given key, or throws an exception if it does not exist.
     *
     * @param keyword the key for the business-item
     * @return the business-item with the given key
     * @throws NullPointerException if the business-item does not exist
     */
    default CirrusItem forceBusinessItem(String keyword) {
        CirrusItem item = businessItems().get(keyword);
        if (item == null) {
            throw new NullPointerException("No business-item named '" + keyword + "' found");
        }
        return item;
    }

    /**
     * Return the business-item-map of the menu See {@link BusinessItemMap}
     *
     * @return business-item-map of the menu
     */
    BusinessItemMap businessItems();

    /**
     * Get the title of the menu
     *
     * @return title of the menu
     */
    @Nullable
    String title();

    /**
     * Set the title of the menu
     *
     * @param title New title of the menu
     * @return this
     */
    MenuSchematic title(String title);

    /**
     * Get the locale of the menu
     *
     * @return locale of the menu
     */
    Locale locale();

    /**
     * Get the type of the menu
     *
     * @return type of the menu
     */
    CirrusInventoryType type();

    /**
     * Set of reserved slots that no item can be placed in
     */
    Set<Integer> reservedSlots();

    /**
     * Get the root-items of the menu This is the core representation of the menu. All items are
     * placed into this map {@link MenuContent} is a map of menu-items
     *
     * @return items of the menu
     */
    MenuContent rootItems();

    /**
     * Get the element of the menu at the given slot. Can not be null. See {@link MenuElement}
     *
     * @param slot Slot to get the element from
     * @return this
     */
    MenuElement element(int slot);

    /**
     * Set the type of the menu. See {@link CirrusInventoryType}
     *
     * @param type type to set
     * @return this
     */
    MenuSchematic type(CirrusInventoryType type);

    /**
     * Set the reservedSlots of the menu.
     *
     * @param reservedSlots reservedSlots to set
     * @return this
     */
    MenuSchematic reservedSlots(Set<Integer> reservedSlots);

    /**
     * Set the business-item-map of the menu. See {@link BusinessItemMap}
     *
     * @param businessItems business-items to set
     * @return this
     */
    MenuSchematic businessItems(BusinessItemMap businessItems);

    /**
     * Remove item at the given slot from the menu
     *
     * @param slot Slot to remove the item from
     * @return this
     */
    MenuSchematic remove(int slot);

    /**
     * Returns an action-handler-string for the given slot if there is any registered or else
     * {@link Optional#empty()}
     *
     * @param slot Slot to get the action-handler-string from
     * @return this
     */
    Optional<String> actionHandlerString(int slot);

    /**
     * Returns an action-handler for the given slot if there is any registered or else
     * {@link Optional#empty()}
     * <p>
     * Internally uses {@link #actionHandlerString(int)} and then get the action-handler
     *
     * @param slot Slot to get the action-handler from
     * @return this
     */
    Optional<ActionHandler> actionHandler(int slot);

    /**
     * Set an item to the menu See {@link CirrusItem}
     *
     * @param item Item to set
     * @return this
     */
    default MenuSchematic set(CirrusItem item) {
        return this.set(item, item.slot(), item.actionHandler());
    }

    /**
     * Set an item to the menu See {@link CirrusBaseItemStack}
     *
     * @param item          Item to set
     * @param slot          slot to set the item to
     * @param actionHandler Action-handler of the item
     * @return this
     */
    MenuSchematic set(CirrusBaseItemStack item, int slot, @Nullable String actionHandler);

    /**
     * Get the element of the menu at the given slot. Will return null if there is no item at the given
     * slot See {@link MenuElement}
     *
     * @param slot Slot to get the item from
     * @return this
     */
    @Nullable
    CirrusBaseItemStack get(int slot);

    /**
     * Returns the sound that will be played when the menu is opened. If no sound is set, returns
     * null.
     *
     * @return the sound that will be played when the menu is opened, or null if no sound is set
     */
    @Nullable
    SimpleSound soundOnOpen();
}
