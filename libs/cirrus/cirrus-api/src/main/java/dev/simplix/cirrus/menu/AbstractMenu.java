package dev.simplix.cirrus.menu;

import dev.simplix.cirrus.schematic.MenuSchematic;
import dev.simplix.cirrus.schematic.impl.SimpleMenuSchematic;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class AbstractMenu extends SimpleMenuSchematic implements Menu {

    protected final MenuSchematic schematic;
    private boolean actionHandlersRegistered;

    protected AbstractMenu() {
        this(new SimpleMenuSchematic());
    }

    @Override
    public final void handleDisplay() {
        if (!actionHandlersRegistered) {
            actionHandlersRegistered = true;
            registerActionHandlers();
        }
        try {
            handleDisplay0();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not handle display", exception);
        }
    }

    protected void registerActionHandlers() {
    }

    protected void handleDisplay0() {

    }

}
