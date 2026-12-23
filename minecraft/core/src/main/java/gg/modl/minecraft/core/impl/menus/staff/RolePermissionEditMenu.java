package gg.modl.minecraft.core.impl.menus.staff;

import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.actionhandler.ActionHandlers;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.model.CallResult;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.request.RolePermissionChange;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.util.CirrusText;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.impl.menus.base.BaseStaffListMenu;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.staff.SuperAdminRole;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class RolePermissionEditMenu extends BaseStaffListMenu<RolePermissionEditMenu.Permission> {
    @Getter @AllArgsConstructor
    public static class Permission {
        private final String node;
        @Setter private boolean enabled;
    }

    private static final String KEY = "menus.role_permissions.";

    private final RoleListMenu.Role role;
    private final RolePermissionCatalog catalog;
    private final RoleEditor editor;
    private final List<Permission> allPermissions = new ArrayList<>();
    private final Set<String> enabledPermissions, originalPermissions;
    private final StaffViewer viewer;
    private final boolean editableRole;
    private final boolean hasPermission;

    public RolePermissionEditMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                                   boolean isAdmin, PanelUrl panelUrl, RoleListMenu.Role role, RolePermissionCatalog catalog,
                                   RoleEditor editor, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        super(PluginServices.locale().text("menus.titles.edit_role", mapOf("role", String.valueOf(role.getName()))), platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, backAction);
        this.role = role;
        this.catalog = catalog;
        this.editor = editor;

        this.editableRole = role.getId() != null && !SuperAdminRole.is(role.getId(), role.getName()) && editor.mayEdit(role);
        this.viewer = new StaffViewer(platform, viewerUuid);
        this.hasPermission = editableRole && viewer.allows(StaffRequirements.MANAGE_ROLES);

        enabledPermissions = new HashSet<>(role.getPermissions());
        originalPermissions = new HashSet<>(role.getPermissions());

        for (String node : catalog.grantableIds())
            allPermissions.add(new Permission(node, enabledPermissions.contains(node)));
    }

    @Override
    protected Map<Integer, CirrusItem> intercept(int menuSize) {
        Map<Integer, CirrusItem> items = super.intercept(menuSize);

        LocaleManager locale = localeManager();
        boolean hasChanges = !enabledPermissions.equals(originalPermissions);
        items.put(MenuSlots.FILTER_BUTTON, CirrusItem.of(
                hasChanges ? CirrusItemType.LIME_DYE : CirrusItemType.GRAY_DYE,
                CirrusText.element(locale.text(KEY + (hasChanges ? "apply_changes" : "no_changes"))),
                MenuItems.lore(locale.text(KEY + (hasChanges ? "apply_changes_lore" : "no_changes_lore")))
        ).actionHandler("applyPermissions"));

        return items;
    }

    @Override
    protected Collection<Permission> items() {
        return hasPermission ? allPermissions : Collections.<Permission>emptyList();
    }

    @Override
    protected CirrusItem emptyPlaceholder() {
        if (!hasPermission)
            return MenuItems.localized(CirrusItemType.BARRIER, "menus.common.no_permission", KEY + "no_permission_lore");
        return createEmptyPlaceholder(localeManager().text("menus.empty.permissions"));
    }

    @Override
    protected CirrusItem mapItem(Permission permission) {
        boolean changed = permission.isEnabled() != originalPermissions.contains(permission.getNode());
        ChatText suffix = changed ? ChatText.literal(" *").colored(NamedColor.YELLOW) : ChatText.empty();
        String displayPrefix = catalog.hasGrantableParent(permission.getNode()) ? "  ↳ " : "";

        if (catalog.grantedByParent(permission.getNode(), enabledPermissions)) {
            CirrusItem item = CirrusItem.of(
                    CirrusItemType.LIME_DYE,
                    CirrusText.element(ChatText.value(displayPrefix + label(permission.getNode())).colored(NamedColor.GREEN)),
                    MenuItems.lore(localeManager().text(KEY + "auto_granted"))
            );
            item.glow();
            return item;
        }

        if (!editor.canGrant(permission.getNode())) {
            return CirrusItem.of(
                permission.isEnabled() ? CirrusItemType.LIME_DYE : CirrusItemType.GRAY_DYE,
                CirrusText.element(ChatText.value(displayPrefix + label(permission.getNode())).colored(NamedColor.DARK_GRAY)),
                MenuItems.lore(localeManager().text(KEY + "not_grantable"))
            );
        }

        return CirrusItem.of(
            permission.isEnabled() ? CirrusItemType.LIME_DYE : CirrusItemType.GRAY_DYE,
            CirrusText.element(ChatText.value(displayPrefix + label(permission.getNode()))
                .colored(permission.isEnabled() ? NamedColor.GREEN : NamedColor.GRAY)
                .append(suffix)),
            MenuItems.lore(localeManager().text(MenuItems.CLICK_TO_TOGGLE))
        );
    }

    private String label(String node) {
        return catalog.nameOf(node);
    }

    boolean toggleable(Permission permission) {
        return editor.canGrant(permission.getNode()) && !catalog.grantedByParent(permission.getNode(), enabledPermissions);
    }

    @Override
    protected void handleItemClick(Click click, Permission permission) {
        if (!mayEdit()) return;

        if (!toggleable(permission)) return;

        boolean newState = !permission.isEnabled();
        permission.setEnabled(newState);

        storeOnlyExplicitlyToggledNode(permission.getNode(), newState);

        RoleListMenu.Role localRole = role.withPermissions(new ArrayList<>(enabledPermissions));
        RolePermissionEditMenu newMenu = new RolePermissionEditMenu(
                platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, localRole, catalog, editor, backAction);
        newMenu.originalPermissions.clear();
        newMenu.originalPermissions.addAll(this.originalPermissions);

        newMenu.allPermissions.clear();
        for (Permission p : this.allPermissions)
            newMenu.allPermissions.add(new Permission(p.getNode(), enabledPermissions.contains(p.getNode())));

        ActionHandlers.openMenu(newMenu).handle(click);
    }

    private void storeOnlyExplicitlyToggledNode(String node, boolean enabled) {
        if (enabled) enabledPermissions.add(node);
        else enabledPermissions.remove(node);
    }

    @Override
    protected void registerActionHandlers() {
        super.registerActionHandlers();

        registerActionHandler("applyPermissions", click -> {
            handleApply(click);
            return CallResult.DENY_GRABBING;
        });
    }

    private boolean mayEdit() {
        return editableRole && viewer.authorize(StaffRequirements.MANAGE_ROLES);
    }

    private void handleApply(Click click) {
        if (!mayEdit()) return;
        RolePermissionChange change = RolePermissionChange.between(originalPermissions, enabledPermissions);
        if (change.isEmpty()) {
            sendMessage(localeManager().text(KEY + "nothing_to_save"));
            return;
        }

        sendMessage(localeManager().text(KEY + "saving", mapOf("role", String.valueOf(role.getName()))));

        String issuerId = PluginServices.cache().getStaffId(viewerUuid);
        MenuAsync.consume(platform, viewerUuid,
                httpClient.updateRolePermissions(role.getId(), change, issuerId), saved -> {
            sendMessage(localeManager().text(KEY + "saved"));
            if (backAction != null) backAction.accept(click.player());
        });
    }
}
