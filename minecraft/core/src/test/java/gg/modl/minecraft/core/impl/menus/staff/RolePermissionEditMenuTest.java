package gg.modl.minecraft.core.impl.menus.staff;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.api.http.response.RolesListResponse.PermissionEntry;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.menus.MenuScreen;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Permissions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RolePermissionEditMenuTest {
    private static final RoleListMenu.Role ADMIN = new RoleListMenu.Role("admin", "Admin", "", new ArrayList<>(), 1, false);
    private static final RoleListMenu.Role MODERATOR = new RoleListMenu.Role("moderator", "Moderator", "", new ArrayList<>(), 2, false);

    private final UUID viewer = UUID.randomUUID();
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final LocaleManager locale = new LocaleManager();
    private final PluginServices services = TestPluginServices.install(cache, locale,
            TestPluginServices.runningGate(cache, locale), null);

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void theEditorOffersExactlyTheGrantablePermissionsOfTheBackendCatalogGroupedByCategory() {
        grant(Permissions.STAFF_MANAGE_ROLES);
        RolePermissionCatalog catalog = RolePermissionCatalog.of(Arrays.asList(
                entry("punishment.modify", "punishment", null, false),
                entry("ticket.view.all", "ticket", null, false),
                entry("punishment.modify.pardon", "punishment", "punishment.modify", false),
                entry("admin.audit.rollback", "admin", null, true),
                entry("punishment.apply.7", "punishment", null, false)));

        assertEquals(Arrays.asList("punishment.modify", "punishment.modify.pardon", "punishment.apply.7", "ticket.view.all"),
                nodes(menu(catalog)));
    }

    @Test
    void aPermissionTheBackendAddsIsOfferedWithoutAPluginChange() {
        grant(Permissions.STAFF_MANAGE_ROLES);

        List<String> nodes = nodes(menu(RolePermissionCatalog.of(Collections.singletonList(
                entry("future.permission", "staff", null, false)))));

        assertEquals(Collections.singletonList("future.permission"), nodes);
    }

    @Test
    void withoutACatalogNothingIsOffered() {
        grant(Permissions.STAFF_MANAGE_ROLES);

        RolePermissionEditMenu menu = menu(RolePermissionCatalog.of(null));

        assertEquals(Collections.emptyList(), nodes(menu));
        assertEquals(CirrusItemType.GRAY_STAINED_GLASS_PANE, menu.emptyPlaceholder().itemType());
    }

    @Test
    void staffWithoutRoleManagementSeeNoEditablePermissions() {
        grant(Permissions.SETTINGS_MODIFY);

        RolePermissionEditMenu menu = menu(RolePermissionCatalog.of(Collections.singletonList(
                entry("punishment.view", "punishment", null, false))));

        assertEquals(Collections.emptyList(), nodes(menu));
        assertEquals(CirrusItemType.BARRIER, menu.emptyPlaceholder().itemType());
    }

    @Test
    void aPermissionTheViewerDoesNotHoldIsShownLockedAndCannotBeToggled() {
        grant(Permissions.STAFF_MANAGE_ROLES, Permissions.PUNISHMENT_VIEW);
        RolePermissionEditMenu menu = menu(RolePermissionCatalog.of(Arrays.asList(
                entry(Permissions.PUNISHMENT_VIEW, "punishment", null, false),
                entry(Permissions.SETTINGS_MODIFY, "admin", null, false))));

        RolePermissionEditMenu.Permission held = permission(menu, Permissions.PUNISHMENT_VIEW);
        RolePermissionEditMenu.Permission lacking = permission(menu, Permissions.SETTINGS_MODIFY);

        assertTrue(menu.toggleable(held));
        assertFalse(menu.toggleable(lacking));
        assertEquals(Collections.singletonList(locale.text("menus.role_permissions.not_grantable").legacyText()),
                lore(menu.mapItem(lacking)));
        assertEquals(Collections.singletonList(locale.text(MenuItems.CLICK_TO_TOGGLE).legacyText()), lore(menu.mapItem(held)));
    }

    @Test
    void theViewersOwnRoleOffersNothingToEdit() {
        grant(Permissions.STAFF_MANAGE_ROLES, Permissions.PUNISHMENT_VIEW);

        RolePermissionEditMenu menu = menu(RolePermissionCatalog.of(Collections.singletonList(
                entry(Permissions.PUNISHMENT_VIEW, "punishment", null, false))), ADMIN);

        assertEquals(Collections.emptyList(), nodes(menu));
        assertEquals(CirrusItemType.BARRIER, menu.emptyPlaceholder().itemType());
    }

    @Test
    void togglingAPermissionOnTheSecondPageStaysThere() {
        List<PermissionEntry> entries = new ArrayList<>();
        List<String> held = new ArrayList<>(Collections.singletonList(Permissions.STAFF_MANAGE_ROLES));
        for (int index = 0; index < 9; index++) {
            entries.add(entry("test.permission." + index, "staff", null, false));
            held.add("test.permission." + index);
        }
        grant(held.toArray(new String[0]));
        int secondItemSlot = 29;

        try (MenuScreen screen = MenuScreen.of(viewer)) {
            menu(RolePermissionCatalog.of(entries)).display(screen.viewer());
            screen.click(MenuSlots.PAGE_NEXT);
            assertEquals(CirrusItemType.GRAY_DYE, screen.item(secondItemSlot).itemType());

            screen.click(secondItemSlot);

            assertTrue(screen.title().endsWith("(2/2)"), screen.title());
            assertEquals(CirrusItemType.LIME_DYE, screen.item(secondItemSlot).itemType());
        }
    }

    static PermissionEntry entry(String id, String category, String parentId, boolean superAdminOnly) {
        return new PermissionEntry(id, "Name of " + id, category, parentId, superAdminOnly);
    }

    private RolePermissionEditMenu menu(RolePermissionCatalog catalog) {
        return menu(catalog, MODERATOR);
    }

    private RolePermissionEditMenu menu(RolePermissionCatalog catalog, RoleListMenu.Role role) {
        return new RolePermissionEditMenu(new FakePlatform(), new FakeModlHttpClient(), viewer, "Admin",
                PanelUrl.of("https://panel.example.com"), role, catalog,
                RoleEditor.of(viewer, Arrays.asList(ADMIN, MODERATOR)), null);
    }

    private void grant(String... permissions) {
        cache.cacheStaffPermissions(viewer, "Admin", "staff-1", "Admin", null, Arrays.asList(permissions));
    }

    private static RolePermissionEditMenu.Permission permission(RolePermissionEditMenu menu, String node) {
        for (RolePermissionEditMenu.Permission permission : menu.items())
            if (permission.getNode().equals(node)) return permission;
        throw new AssertionError("No permission " + node);
    }

    private static List<String> lore(CirrusItem item) {
        return item.lore().stream().map(CirrusChatElement::asLegacyText).collect(Collectors.toList());
    }

    private static List<String> nodes(RolePermissionEditMenu menu) {
        List<String> nodes = new ArrayList<>();
        for (RolePermissionEditMenu.Permission permission : menu.items()) nodes.add(permission.getNode());
        return nodes;
    }
}
