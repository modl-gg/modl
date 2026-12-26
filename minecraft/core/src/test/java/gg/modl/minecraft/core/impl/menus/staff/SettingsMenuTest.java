package gg.modl.minecraft.core.impl.menus.staff;

import dev.simplix.cirrus.item.CirrusBaseItemStack;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsMenuTest {
    private static final String ROLE_LINE = "menus.settings.information.role";

    private final UUID viewer = UUID.randomUUID();
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final LocaleManager locale = new LocaleManager();
    private final PluginServices services = TestPluginServices.install(cache, locale);

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void informationShowsTheViewersOwnRole() {
        for (String role : new String[]{"Admin", "Moderator", "Helper", "Event Team"}) {
            cache.cacheStaffPermissions(viewer, "staff", "staff-1", role, null, Collections.<String>emptyList());

            assertTrue(informationLore().contains(roleLine(role)), role);
        }
    }

    @Test
    void theSuperAdminRoleIsShownByName() {
        cache.cacheStaffPermissions(viewer, "owner", "staff-0", "Super Admin", null, Collections.<String>emptyList());

        assertTrue(informationLore().contains(roleLine("Super Admin")));
    }

    @Test
    void aViewerWithoutAKnownRoleSeesTheStaffWord() {
        assertTrue(informationLore().contains(roleLine(locale.staffWord().legacyText())));
    }

    private List<String> informationLore() {
        SettingsMenu menu = new SettingsMenu(new FakePlatform(), new FakeModlHttpClient(), viewer, "staff",
                PanelUrl.of("https://panel.example.com"), null);
        CirrusBaseItemStack information = menu.get(MenuSlots.SETTINGS_INFO);
        return information.lore().stream().map(CirrusChatElement::asLegacyText).collect(Collectors.toList());
    }

    private String roleLine(String role) {
        return CirrusChatElement.ofLegacyText(locale.text(ROLE_LINE, mapOf("role", role)).legacyText()).asLegacyText();
    }
}
