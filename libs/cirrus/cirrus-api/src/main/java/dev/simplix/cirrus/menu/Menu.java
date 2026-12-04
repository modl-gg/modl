package dev.simplix.cirrus.menu;

import dev.simplix.cirrus.actionhandler.ActionHandler;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.schematic.MenuSchematic;
import java.util.function.Consumer;

public interface Menu extends MenuSchematic {

    void registerActionHandler(String actionHandlerString, Consumer<Click> clickConsumer);

    @SuppressWarnings("overloads")
    void registerActionHandler(String actionHandlerString, ActionHandler actionHandler);

    void loadFrom(MenuSchematic menuSchematic);

    void handleDisplay();

    DisplayedMenu display(CirrusPlayerWrapper player);

    void handleClose();

}
