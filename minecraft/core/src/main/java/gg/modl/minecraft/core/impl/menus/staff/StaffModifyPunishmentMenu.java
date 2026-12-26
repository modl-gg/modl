package gg.modl.minecraft.core.impl.menus.staff;

import gg.modl.minecraft.core.staff.action.StaffRequirements;
import org.jspecify.annotations.Nullable;
import dev.simplix.cirrus.menu.DisplayedMenu;
import gg.modl.minecraft.core.connection.PanelUrl;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.base.BaseStaffMenu;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.impl.menus.util.PunishmentModificationActions;
import gg.modl.minecraft.core.impl.menus.util.PunishmentItemRenderer;
import gg.modl.minecraft.core.impl.menus.util.PunishmentModifyItemFactory;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;

import java.util.UUID;
import java.util.function.Consumer;

public class StaffModifyPunishmentMenu extends BaseStaffMenu {
    private final Account targetAccount;
    private final Punishment punishment;
    private final Consumer<CirrusPlayerWrapper> menuBackAction, refreshAction;
    private final PunishmentModificationActions modActions;

    public StaffModifyPunishmentMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                                      Account targetAccount, Punishment punishment, PanelUrl panelUrl,
                                      Consumer<CirrusPlayerWrapper> menuBackAction,
                                      Consumer<CirrusPlayerWrapper> refreshAction) {
        super(platform, httpClient, viewerUuid, viewerName, panelUrl, menuBackAction);
        this.targetAccount = targetAccount;
        this.punishment = punishment;
        this.menuBackAction = menuBackAction;
        this.refreshAction = refreshAction;
        this.modActions = new PunishmentModificationActions(platform, httpClient, viewerUuid, viewerName,
                targetAccount.getMinecraftUuid(), punishment, this::sendMessage,
                click -> refreshAction.accept(click.player()), this::display);

        title(localeManager().text("menus.titles.modify_punishment"));
        buildMenu();
    }

    private void buildMenu() {
        buildHeader();

        set(PunishmentItemRenderer.renderSubject(punishment).slot(MenuSlots.MODIFY_SUBJECT));
        StaffViewer viewer = new StaffViewer(platform, viewerUuid);
        new PunishmentModifyItemFactory(punishment).itemsFor(viewer::allows).forEach(this::set);
    }

    @Override
    public @Nullable DisplayedMenu display(CirrusPlayerWrapper player) {
        return new StaffViewer(platform, viewerUuid).authorize(StaffRequirements.VIEW_PLAYERS) ? super.display(player) : null;
    }

    @Override
    protected void registerActionHandlers() {
        super.registerActionHandlers();

        modActions.registerHandlers(this::registerActionHandler, chrome, targetAccount, this::reopen);
    }

    private void reopen(CirrusPlayerWrapper player) {
        new StaffModifyPunishmentMenu(platform, httpClient, viewerUuid, viewerName, targetAccount, punishment,
                panelUrl, menuBackAction, refreshAction).display(player);
    }
}
