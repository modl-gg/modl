package gg.modl.minecraft.core.impl.menus.staff;

import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.actionhandler.ActionHandlers;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.RolesListResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.util.CirrusText;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.impl.menus.base.BaseStaffListMenu;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.staff.SuperAdminRole;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class RoleListMenu extends BaseStaffListMenu<RoleListMenu.Role> {
    private static final String KEY = "menus.roles.";

    @Getter
    public static class Role {
        private final String id, name, description;
        private final List<String> permissions;
        private final int order;
        private final boolean superAdmin;

        public Role(String id, String name, String description, List<String> permissions, int order, boolean superAdmin) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.permissions = permissions;
            this.order = order;
            this.superAdmin = superAdmin;
        }

        static Role of(RolesListResponse.RoleEntry entry) {
            return new Role(entry.getId(), entry.getName(), entry.getDescription(),
                    entry.getPermissions() != null ? entry.getPermissions() : Collections.<String>emptyList(), entry.getOrder(),
                    SuperAdminRole.is(entry.getSuperAdmin(), entry.getName()));
        }

        Role withPermissions(List<String> replacement) {
            return new Role(id, name, description, replacement, order, superAdmin);
        }
    }

    private final List<Role> roles = new ArrayList<>();
    private volatile RolePermissionCatalog catalog = RolePermissionCatalog.of(null);
    private volatile RoleEditor editor;
    private final StaffViewer viewer;
    private final boolean hasPermission;
    @Getter private CompletableFuture<Void> dataFuture;

    public RoleListMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                        boolean isAdmin, PanelUrl panelUrl, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        super(PluginServices.locale().text("menus.titles.edit_roles"), platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, backAction);

        this.viewer = new StaffViewer(platform, viewerUuid);
        this.hasPermission = viewer.allows(StaffRequirements.MANAGE_ROLES);
        this.editor = RoleEditor.unranked(viewerUuid);

        if (hasPermission)
            this.dataFuture = fetchRoles();
        else
            this.dataFuture = CompletableFuture.completedFuture(null);
    }

    private CompletableFuture<Void> fetchRoles() {
        return httpClient.getRoles().thenAccept(response -> {
            if (response != null && response.getRoles() != null) {
                catalog = RolePermissionCatalog.of(response.getPermissionCatalog());
                roles.clear();
                for (RolesListResponse.RoleEntry entry : response.getRoles()) {
                    Role role = Role.of(entry);
                    if (!role.isSuperAdmin()) {
                        roles.add(role);
                    }
                }
                editor = RoleEditor.of(viewerUuid, roles);
            }
        });
    }

    @Override
    protected Collection<Role> items() {
        return hasPermission ? roles : Collections.<Role>emptyList();
    }

    @Override
    protected CirrusItem emptyPlaceholder() {
        if (!hasPermission)
            return MenuItems.localized(CirrusItemType.BARRIER, "menus.common.no_permission", KEY + "no_permission_lore");
        return createEmptyPlaceholder(localeManager().text("menus.empty.roles"));
    }

    @Override
    protected CirrusItem mapItem(Role role) {
        LocaleManager locale = localeManager();

        List<ChatText> lore = new ArrayList<>();

        if (role.getDescription() != null && !role.getDescription().isEmpty()) {
            lore.add(ChatText.value(role.getDescription()).colored(NamedColor.WHITE));
            lore.add(ChatText.empty());
        }

        lore.add(locale.text(KEY + "permission_count", mapOf("count", String.valueOf(role.getPermissions().size()))));
        lore.add(ChatText.empty());
        RoleEditor.Lock lock = editor.lockOf(role);
        lore.add(locale.text(lock == RoleEditor.Lock.NONE ? KEY + "click_to_edit" : lockMessageKey(lock)));

        return CirrusItem.of(
            CirrusItemType.PAPER,
            CirrusText.element(ChatText.value(role.getName()).colored(lock == RoleEditor.Lock.NONE ? NamedColor.GOLD : NamedColor.GRAY)),
                MenuItems.lore(lore)
        );
    }

    private static String lockMessageKey(RoleEditor.Lock lock) {
        return KEY + (lock == RoleEditor.Lock.OWN_ROLE ? "cannot_edit_own" : "cannot_edit_rank");
    }

    @Override
    protected void handleItemClick(Click click, Role role) {
        if (!viewer.authorize(StaffRequirements.MANAGE_ROLES)) return;

        RoleEditor.Lock lock = editor.lockOf(role);
        if (lock != RoleEditor.Lock.NONE) {
            sendMessage(localeManager().text(lockMessageKey(lock)));
            return;
        }

        ActionHandlers.openMenu(
                new RolePermissionEditMenu(platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, role, catalog, editor,
                        player -> {
                            RoleListMenu m = new RoleListMenu(platform, httpClient, viewerUuid, viewerName, isAdmin, panelUrl, backAction);
                            MenuAsync.displayWhenLoaded(platform, m.getDataFuture(), player, m::display);
                        }))
                .handle(click);
    }
}
