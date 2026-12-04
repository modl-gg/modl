package dev.simplix.cirrus.menu;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.service.MenuBuildService;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DisplayedMenu {

    private final Menu value;
    private final Object nativeMenu;
    private final CirrusPlayerWrapper player;
    private final MenuBuildService menuBuildService;
    private final Long id;
    private final AtomicBoolean closed;

    public DisplayedMenu(
        Menu value,
        Object nativeMenu,
        CirrusPlayerWrapper player,
        MenuBuildService menuBuildService,
        Long id,
        AtomicBoolean closed) {
        this.value = value;
        this.nativeMenu = nativeMenu;
        this.player = player;
        this.menuBuildService = menuBuildService;
        this.id = id;
        this.closed = closed;
    }

    public DisplayedMenu(
        Menu value,
        Object nativeMenu,
        CirrusPlayerWrapper player,
        MenuBuildService menuBuildService,
        Long id) {
        this(value, nativeMenu, player, menuBuildService, id, new AtomicBoolean(false));
        Menus.register(player.uuid(), this);
    }

    public Menu value() {
        return this.value;
    }

    public Object nativeMenu() {
        return this.nativeMenu;
    }

    public CirrusPlayerWrapper player() {
        return this.player;
    }

    public MenuBuildService menuBuildService() {
        return this.menuBuildService;
    }

    public Long id() {
        return this.id;
    }

    public AtomicBoolean closed() {
        return this.closed;
    }

    public void update() {
        this.menuBuildService.updateMenu(this);
    }

    public void close() {
        this.menuBuildService.closeMenu(this);
    }
}
