package gg.modl.minecraft.core.impl.menus.inspect;

import dev.simplix.cirrus.item.CirrusBaseItemStack;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.response.PlayerStandingResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.config.ConfigurationReload;
import gg.modl.minecraft.core.config.GuiConfigSource;
import gg.modl.minecraft.core.config.PunishGuiConfig;
import gg.modl.minecraft.core.config.ReportGuiConfig;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.menus.MenuScreen;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.OffenseLevelText;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.punishment.PunishmentTypeCacheManager;
import gg.modl.minecraft.core.staff.PermissionUtil;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Permissions;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureLimiter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PunishMenuTest {
    private static final UUID VIEWER = UUID.fromString("123e4567-e89b-12d3-a456-426614174811");
    private static final UUID TARGET = UUID.fromString("123e4567-e89b-12d3-a456-426614174812");
    private static final int CHAT_ABUSE = 6, TEAM_ABUSE = 12, CHAT_ABUSE_SLOT = 28, TEAM_ABUSE_SLOT = 32;

    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final LocaleManager locale = new LocaleManager();
    private final FakePlatform platform = new FakePlatform().register(new AbstractPlayer(VIEWER, "Staff", true));
    private final StandingClient client = new StandingClient();
    private PluginServices services;

    @BeforeEach
    void install() {
        services = new PluginServices(cache, locale, null, TestPluginServices.runningGate(cache, locale), null, null, null, null,
                new PunishmentTypeCacheManager(), PanelUrl.of("https://panel.example.com"), new PackagedGuiConfigs(),
                new ConfigurationReload(Runnable::run, locale, () -> { }, () -> { }), TestPluginServices.EVIDENCE,
                new VoiceCaptureLimiter(System::currentTimeMillis));
        PluginServices.install(services);
        cache.cacheSkinTexture(TARGET, "texture");
    }

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void oneStandingServesEveryType() {
        grant(PermissionUtil.punishmentApplyPermission(CHAT_ABUSE), PermissionUtil.punishmentApplyPermission(TEAM_ABUSE));
        client.standing.complete(new PlayerStandingResponse("Low", "Habitual", 1, 9, Collections.emptyList()));

        try (MenuScreen screen = open()) {
            assertEquals(1, client.standingRequests);
            assertLoreHas(screen.item(CHAT_ABUSE_SLOT),
                    PunishTypeLore.socialStatusLine(OffenseLevelText.of(locale, "Low"), locale).legacyText());
            assertLoreHas(screen.item(TEAM_ABUSE_SLOT),
                    PunishTypeLore.gameplayStatusLine(OffenseLevelText.of(locale, "Habitual"), locale).legacyText());
        }
    }

    @Test
    void aFailedStandingIsShownAsUnknownAndTheMenuStillOpens() {
        grant(PermissionUtil.punishmentApplyPermission(CHAT_ABUSE));
        client.standing.completeExceptionally(new IllegalStateException("not reachable"));

        try (MenuScreen screen = open()) {
            assertLoreHas(screen.item(CHAT_ABUSE_SLOT),
                    PunishTypeLore.socialStatusLine(locale.unknownWord(), locale).legacyText());
        }
    }

    @Test
    void nothingIsAskedForStaffWhoMayApplyNoneOfTheTypes() {
        grant();

        try (MenuScreen screen = open()) {
            assertEquals(1, screen.openedMenus());
            assertEquals(0, client.standingRequests);
        }
    }

    private MenuScreen open() {
        MenuScreen screen = MenuScreen.of(VIEWER);
        PunishMenu menu = new PunishMenu(platform, client, VIEWER, "Staff",
                new InspectContext(TestAccounts.account(TARGET, "Target"), 0, 0), null);
        menu.getDataFuture().join();
        menu.display(screen.viewer());
        return screen;
    }

    private void grant(String... applyPermissions) {
        List<String> permissions = new ArrayList<>(Arrays.asList(applyPermissions));
        permissions.add(Permissions.PUNISHMENT_VIEW);
        cache.cacheStaffPermissions(VIEWER, "Staff", "staff-1", "Helper", null, permissions);
    }

    private static void assertLoreHas(CirrusBaseItemStack item, String line) {
        List<String> lore = item.lore().stream().map(CirrusChatElement::asLegacyText).collect(Collectors.toList());
        assertTrue(lore.contains(line), lore.toString());
    }

    private static PunishmentTypeData type(int ordinal, String category) {
        return new PunishmentTypeData("Type " + ordinal, category, "", "", null, null, null, null, null, null, null, null,
                ordinal, ordinal, true, null);
    }

    private static final class StandingClient extends FakeModlHttpClient {
        private final CompletableFuture<PlayerStandingResponse> standing = new CompletableFuture<>();
        private int standingRequests;

        @Override
        public CompletableFuture<PunishmentTypesResponse> getPunishmentTypes() {
            return CompletableFuture.completedFuture(new PunishmentTypesResponse(
                    Arrays.asList(type(CHAT_ABUSE, "Social"), type(TEAM_ABUSE, "Gameplay")), 200));
        }

        @Override
        public CompletableFuture<PlayerStandingResponse> getPlayerStanding(UUID uuid) {
            standingRequests++;
            return standing;
        }
    }

    private static final class PackagedGuiConfigs implements GuiConfigSource {
        @Override
        public PunishGuiConfig getPunishGuiConfig() {
            return PunishGuiConfig.createDefault();
        }

        @Override
        public ReportGuiConfig getReportGuiConfig() {
            return ReportGuiConfig.createDefault();
        }
    }
}
