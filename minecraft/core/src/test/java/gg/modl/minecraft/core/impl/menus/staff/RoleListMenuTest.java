package gg.modl.minecraft.core.impl.menus.staff;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.api.http.response.RolesListResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.util.Permissions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RoleListMenuTest {
    private final UUID viewer = UUID.randomUUID();
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final LocaleManager locale = new LocaleManager();
    private final PluginServices services = TestPluginServices.install(cache, locale);

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void theViewersOwnRoleAndRolesAtOrAboveItsRankAreShownLocked() {
        cache.cacheStaffPermissions(viewer, "Viewer", "staff-1", "Admin", null,
                Collections.singletonList(Permissions.STAFF_MANAGE_ROLES));
        RoleListMenu menu = menu();

        assertEquals(Arrays.asList("Head Admin", "Admin", "Moderator"), names(menu));
        assertEquals(NamedColor.GRAY.legacy() + "Head Admin", name(menu, "Head Admin"));
        assertEquals(locale.text("menus.roles.cannot_edit_rank").legacyText(), lastLoreLine(menu, "Head Admin"));
        assertEquals(NamedColor.GRAY.legacy() + "Admin", name(menu, "Admin"));
        assertEquals(locale.text("menus.roles.cannot_edit_own").legacyText(), lastLoreLine(menu, "Admin"));
        assertEquals(NamedColor.GOLD.legacy() + "Moderator", name(menu, "Moderator"));
        assertEquals(locale.text("menus.roles.click_to_edit").legacyText(), lastLoreLine(menu, "Moderator"));
    }

    @Test
    void theSuperAdminSeesEveryListedRoleEditable() {
        cache.cacheStaffPermissions(viewer, "Owner", "staff-0", "Super Admin", null, Collections.<String>emptyList());
        RoleListMenu menu = menu();

        assertEquals(Arrays.asList("Head Admin", "Admin", "Moderator"), names(menu));
        for (String role : names(menu))
            assertEquals(locale.text("menus.roles.click_to_edit").legacyText(), lastLoreLine(menu, role));
    }

    private RoleListMenu menu() {
        RoleListMenu menu = new RoleListMenu(new FakePlatform(), new FakeModlHttpClient() {
            @Override
            public CompletableFuture<RolesListResponse> getRoles() {
                return CompletableFuture.completedFuture(new RolesListResponse(Arrays.asList(
                        role("super-admin", "Owner", 0, true), role("head-admin", "Head Admin", 1, false),
                        role("admin", "Admin", 2, false), role("moderator", "Moderator", 3, false)),
                        Collections.<RolesListResponse.PermissionEntry>emptyList(), 200));
            }
        }, viewer, "Viewer", false, PanelUrl.of("https://panel.example.com"), null);
        menu.getDataFuture().join();
        return menu;
    }

    private static RolesListResponse.RoleEntry role(String id, String name, int order, boolean superAdmin) {
        return new RolesListResponse.RoleEntry(id, name, "", Collections.<String>emptyList(), false, order, superAdmin);
    }

    private static List<String> names(RoleListMenu menu) {
        List<String> names = new ArrayList<>();
        for (RoleListMenu.Role role : menu.items()) names.add(role.getName());
        return names;
    }

    private static RoleListMenu.Role role(RoleListMenu menu, String name) {
        for (RoleListMenu.Role role : menu.items())
            if (role.getName().equals(name)) return role;
        throw new AssertionError("No role " + name);
    }

    private static String name(RoleListMenu menu, String role) {
        CirrusItem item = menu.mapItem(role(menu, role));
        return item.displayName().asLegacyText();
    }

    private static String lastLoreLine(RoleListMenu menu, String role) {
        List<CirrusChatElement> lore = menu.mapItem(role(menu, role)).lore();
        return lore.get(lore.size() - 1).asLegacyText();
    }
}
