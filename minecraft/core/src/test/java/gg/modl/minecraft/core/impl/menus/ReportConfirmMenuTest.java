package gg.modl.minecraft.core.impl.menus;

import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.menu.Menu;
import dev.simplix.cirrus.menu.Menus;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.service.CirrusServiceRegistry;
import dev.simplix.cirrus.service.MenuBuildService;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.config.ReportGuiConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.support.FakeCirrusPlayerWrapper;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportConfirmMenuTest {
    private static final AbstractPlayer REPORTER =
            new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174700"), "Reporter", true);
    private static final AbstractPlayer TARGET =
            new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174701"), "Target", true);
    private static final int MENU_SLOTS = 27;

    private final DisplayingMenus menus = new DisplayingMenus();
    private LocaleManager locale;

    @BeforeEach
    void installServices() {
        locale = new LocaleManager();
        TestPluginServices.install(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), locale);
        CirrusServiceRegistry.register(MenuBuildService.class, menus);
    }

    @AfterEach
    void unregisterMenus() {
        Menus.remove(REPORTER.getUuid());
        CirrusServiceRegistry.unregister(MenuBuildService.class, menus);
    }

    @Test
    void aVoiceOfferThatArrivesWhileTheMenuIsOpenAddsItsToggleBesideTheOneReplayToggle() {
        CompletableFuture<Boolean> offer = new CompletableFuture<>();
        ReportData reportData = new ReportData("Cheating", false);
        reportData.setReplayCapture(true);
        reportData.setVoiceOffer(offer);
        ReportConfirmMenu menu = new ReportConfirmMenu(REPORTER, TARGET, new FakeModlHttpClient(), locale, new FakePlatform(),
                ReportGuiConfig.createDefault(), new ChatMessageCache(), reportData);
        menu.display(new FakeCirrusPlayerWrapper(REPORTER.getUuid()));
        assertEquals(Collections.singletonList(ReportConfirmMenu.REPLAY_SLOT), slotsOf(menu, "toggleReplay"));
        assertEquals(Collections.<Integer>emptyList(), slotsOf(menu, "toggleVoice"));

        offer.complete(true);

        assertEquals(1, menus.updates);
        assertEquals(Collections.singletonList(ReportConfirmMenu.REPLAY_SLOT), slotsOf(menu, "toggleReplay"));
        assertEquals(Collections.singletonList(ReportConfirmMenu.VOICE_SLOT), slotsOf(menu, "toggleVoice"));
    }

    @Test
    void clickingAToggleRedrawsTheOpenMenu() {
        ReportData reportData = new ReportData("Cheating", false);
        reportData.setReplayCapture(true);
        reportData.setVoiceOffer(CompletableFuture.completedFuture(true));
        ReportConfirmMenu menu = new ReportConfirmMenu(REPORTER, TARGET, new FakeModlHttpClient(), locale, new FakePlatform(),
                ReportGuiConfig.createDefault(), new ChatMessageCache(), reportData);
        menu.registerActionHandlers();
        DisplayedMenu displayed = menu.display(new FakeCirrusPlayerWrapper(REPORTER.getUuid()));

        menu.actionHandler(ReportConfirmMenu.VOICE_SLOT).orElseThrow(AssertionError::new)
                .handle(new Click(CirrusClickType.LEFT_CLICK, displayed, null, ReportConfirmMenu.VOICE_SLOT));
        menu.actionHandler(ReportConfirmMenu.REPLAY_SLOT).orElseThrow(AssertionError::new)
                .handle(new Click(CirrusClickType.LEFT_CLICK, displayed, null, ReportConfirmMenu.REPLAY_SLOT));

        assertTrue(reportData.isAttachVoice());
        assertTrue(reportData.isAttachReplay());
        assertEquals(2, menus.updates);
    }

    private static List<Integer> slotsOf(ReportConfirmMenu menu, String action) {
        return IntStream.range(0, MENU_SLOTS)
                .filter(slot -> menu.get(slot) != null && action.equals(menu.actionHandlerString(slot).orElse(null)))
                .boxed()
                .collect(Collectors.toList());
    }

    private static final class DisplayingMenus implements MenuBuildService {
        private int updates;

        @Override
        public DisplayedMenu openAndBuildMenu0(Menu menu, CirrusPlayerWrapper playerWrapper) {
            return new DisplayedMenu(menu, null, playerWrapper, this, 1L);
        }

        @Override
        public void updateMenu(DisplayedMenu displayedMenu) {
            updates++;
        }

        @Override
        public void closeMenu0(DisplayedMenu displayedMenu) {
        }
    }
}
