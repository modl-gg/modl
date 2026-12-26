package gg.modl.minecraft.core.impl.menus;

import dev.simplix.cirrus.item.CirrusBaseItemStack;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.menu.Menu;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.service.CirrusServiceRegistry;
import dev.simplix.cirrus.service.MenuBuildService;
import gg.modl.minecraft.core.support.FakeCirrusPlayerWrapper;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MenuScreen implements MenuBuildService, AutoCloseable {
    private final CirrusPlayerWrapper viewer;
    private final List<DisplayedMenu> opened = new ArrayList<>();
    private int updates;

    private MenuScreen(UUID viewer) {
        this.viewer = new FakeCirrusPlayerWrapper(viewer);
    }

    public static MenuScreen of(UUID viewer) {
        MenuScreen screen = new MenuScreen(viewer);
        CirrusServiceRegistry.register(MenuBuildService.class, screen);
        return screen;
    }

    public CirrusPlayerWrapper viewer() {
        return viewer;
    }

    public int openedMenus() {
        return opened.size();
    }

    public int updates() {
        return updates;
    }

    public Menu menu() {
        return shown().value();
    }

    public String title() {
        return String.valueOf(menu().title());
    }

    public @Nullable CirrusBaseItemStack item(int slot) {
        return menu().get(slot);
    }

    public void click(int slot) {
        click(slot, CirrusClickType.LEFT_CLICK);
    }

    public void rightClick(int slot) {
        click(slot, CirrusClickType.RIGHT_CLICK);
    }

    private void click(int slot, CirrusClickType type) {
        DisplayedMenu shown = shown();
        shown.value().actionHandler(slot)
                .orElseThrow(() -> new AssertionError("Slot " + slot + " does nothing in " + title()))
                .handle(new Click(type, shown, shown.value().get(slot), slot));
    }

    private DisplayedMenu shown() {
        if (opened.isEmpty()) throw new AssertionError("No menu was opened");
        return opened.get(opened.size() - 1);
    }

    @Override
    public DisplayedMenu openAndBuildMenu0(Menu menu, CirrusPlayerWrapper player) {
        DisplayedMenu displayed = new DisplayedMenu(menu, null, player, this, (long) opened.size(), new AtomicBoolean());
        opened.add(displayed);
        return displayed;
    }

    @Override
    public void updateMenu(DisplayedMenu displayedMenu) {
        updates++;
    }

    @Override
    public void closeMenu0(DisplayedMenu displayedMenu) {
    }

    @Override
    public void close() {
        CirrusServiceRegistry.unregister(MenuBuildService.class, this);
    }
}
