package dev.simplix.cirrus.actionhandler;

import dev.simplix.cirrus.actionhandlers.OpenMenuActionHandler;
import dev.simplix.cirrus.menu.Menu;
import dev.simplix.cirrus.menus.AbstractBrowser;
import dev.simplix.cirrus.model.CallResult;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

/**
 * The ActionHandlers` class is a utility class that provides a set of common {@link ActionHandler}
 * implementations that can be used to handle menu item clicks. An {@link ActionHandler} is a
 * functional interface that is used to specify the behavior of a menu item when it is clicked.
 *
 * @see dev.simplix.cirrus.actionhandler.ActionHandler
 */
@UtilityClass
@Slf4j
public class ActionHandlers {

    /**
     * Returns an {@link ActionHandler} that opens the specified {@link Menu} when the menu item is
     * clicked.
     *
     * @param menu The {@link Menu} to open when the item is clicked
     * @return An {@link ActionHandler} that opens the specified {@link Menu} when the menu item is
     * clicked
     */

    public ActionHandler openMenu(Menu menu) {
        return new OpenMenuActionHandler(menu);
    }

    /**
     * Returns an {@link ActionHandler} that opens the specified `AbstractBrowser` when the menu item
     * is clicked.
     *
     * @param browser The `AbstractBrowser` to open when the item is clicked
     * @return An {@link ActionHandler} that opens the specified `AbstractBrowser` when the menu item
     * is clicked
     */
    public ActionHandler openMenu(AbstractBrowser<?> browser) {
        return click -> {
            browser.display(click.player());
            return CallResult.DENY_GRABBING;
        };
    }
}