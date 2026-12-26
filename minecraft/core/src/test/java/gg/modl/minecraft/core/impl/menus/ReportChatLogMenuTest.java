package gg.modl.minecraft.core.impl.menus;

import dev.simplix.cirrus.item.CirrusBaseItemStack;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.menu.Menu;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.service.CirrusServiceRegistry;
import dev.simplix.cirrus.service.MenuBuildService;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.config.ReportGuiConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.LegacyLines;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportChatLogMenuTest {
    private static final AbstractPlayer REPORTER =
            new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174500"), "Reporter", true);
    private static final AbstractPlayer TARGET =
            new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174501"), "Target", true);
    private static final int DETAILS_BACK_SLOT = 22, SKIP_DETAILS_SLOT = 15;

    private final RecordingMenus menus = new RecordingMenus();
    private LocaleManager locale;

    @BeforeEach
    void installServices() {
        locale = new LocaleManager();
        TestPluginServices.install(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), locale);
        CirrusServiceRegistry.register(MenuBuildService.class, menus);
    }

    @AfterEach
    void unregisterMenus() {
        CirrusServiceRegistry.unregister(MenuBuildService.class, menus);
    }

    @Test
    void replayOnlyStepUsesReplayLabelsAndReplaySkullLore() {
        ReportChatLogMenu menu = menu(false, true);

        assertEquals(locale.text("messages.report_capture_replay").legacyText(), name(menu.get(11)));
        assertEquals(LegacyLines.of(locale.textLines("messages.report_capture_replay_lore")), lore(menu.get(11)));
        assertEquals(locale.text("messages.report_skip_replay").legacyText(), name(menu.get(15)));
        assertEquals(LegacyLines.of(locale.textLines("messages.report_skip_replay_lore")), lore(menu.get(15)));
        assertEquals(skullLore("messages.report_skull_replay"), lore(menu.get(13)));
        assertNotEquals(skullLore("messages.report_skull_chat_log"), lore(menu.get(13)));
    }

    @Test
    void chatOnlyStepKeepsChatLogSkullLore() {
        ReportChatLogMenu menu = menu(true, false);

        assertEquals(locale.text("messages.report_attach_chat").legacyText(), name(menu.get(11)));
        assertEquals(locale.text("messages.report_skip_chat").legacyText(), name(menu.get(15)));
        assertEquals(skullLore("messages.report_skull_chat_log"), lore(menu.get(13)));
    }

    @Test
    void combinedStepUsesCombinedSkullLoreAndLocalizedToggles() {
        ReportChatLogMenu menu = menu(true, true);

        assertEquals(skullLore("messages.report_skull_evidence"), lore(menu.get(4)));
        assertEquals(Collections.singletonList(locale.text("messages.report_chat_click_to_attach").legacyText()),
                lore(menu.get(10)));
        assertEquals(locale.text("messages.report_capture_replay").legacyText(), name(menu.get(16)));
        assertEquals(Arrays.asList(locale.text("messages.report_replay_not_attached").legacyText(), "",
                locale.text("menus.common.click_to_toggle").legacyText()), lore(menu.get(16)));
        assertEquals(locale.text("messages.report_continue").legacyText(), name(menu.get(22)));
        assertEquals(LegacyLines.of(locale.textLines("messages.report_continue_lore")), lore(menu.get(22)));
        assertEquals(locale.text("menus.common.back").legacyText(), name(menu.get(26)));
    }

    @Test
    void clickingAToggleOfTheCombinedStepRedrawsTheOpenMenu() {
        ReportData reportData = reportData(true, true);

        click(menu(reportData, new ChatMessageCache()), 16);

        assertTrue(reportData.isAttachReplay());
        assertEquals(1, menus.updates);
    }

    @Test
    void skippingTheChatLogAfterAttachingItDropsTheAttachedLog() {
        ReportData reportData = reportData(true, false);
        ChatMessageCache chat = new ChatMessageCache();
        chat.addMessage("lobby", TARGET.getUuid().toString(), TARGET.getUsername(), "buy cheap coins");

        click(menu(reportData, chat), 11);
        assertNotNull(reportData.getChatLog());

        click(menu(reportData, chat), 15);
        assertNull(reportData.getChatLog());
    }

    @Test
    void skippingTheReplayAfterCapturingItDropsTheReplay() {
        ReportData reportData = reportData(false, true);

        click(menu(reportData, new ChatMessageCache()), 11);
        assertTrue(reportData.isAttachReplay());

        click(menu(reportData, new ChatMessageCache()), 15);
        assertFalse(reportData.isAttachReplay());
    }

    @Test
    void skippingTheDetailsAfterEnteringThemDropsThem() {
        ReportData reportData = reportData(false, false);
        reportData.setDetails("flies over the wall");
        ReportDetailsMenu details = new ReportDetailsMenu(REPORTER, TARGET, new FakeModlHttpClient(), locale,
                new FakePlatform(), ReportGuiConfig.createDefault(), new ChatMessageCache(), reportData);
        details.registerActionHandlers();

        details.actionHandler(SKIP_DETAILS_SLOT).orElseThrow(AssertionError::new).handle(click());

        assertNull(reportData.getDetails());
        assertInstanceOf(ReportConfirmMenu.class, menus.opened.get(menus.opened.size() - 1));
    }

    @Test
    void aChatReportOpensItsEvidenceStepWithoutWaitingForTheReplayOffer() {
        ReportData reportData = reportData(true, false);
        reportData.setReplayOffer(new CompletableFuture<>());

        assertTrue(reportData.hasEvidenceStep());
        assertEquals(skullLore("messages.report_skull_chat_log"), lore(menu(reportData, new ChatMessageCache()).get(13)));
    }

    @Test
    void theDetailsStepOfAnEvidenceCategoryGoesBackToTheEvidenceStep() {
        ReportDetailsMenu details = new ReportDetailsMenu(REPORTER, TARGET, new FakeModlHttpClient(), locale,
                new FakePlatform(), ReportGuiConfig.createDefault(), new ChatMessageCache(), reportData(true, false));
        details.registerActionHandlers();

        details.actionHandler(DETAILS_BACK_SLOT).orElseThrow(AssertionError::new).handle(click());

        assertInstanceOf(ReportChatLogMenu.class, menus.opened.get(menus.opened.size() - 1));
    }

    @Test
    void theDetailsStepOfAPlainCategoryGoesBackToTheCategories() {
        ReportDetailsMenu details = new ReportDetailsMenu(REPORTER, TARGET, new FakeModlHttpClient(), locale,
                new FakePlatform(), ReportGuiConfig.createDefault(), new ChatMessageCache(), reportData(false, false));
        details.registerActionHandlers();

        details.actionHandler(DETAILS_BACK_SLOT).orElseThrow(AssertionError::new).handle(click());

        assertInstanceOf(ReportMenu.class, menus.opened.get(menus.opened.size() - 1));
    }

    private ReportChatLogMenu menu(boolean chatReport, boolean replayCapture) {
        return menu(reportData(chatReport, replayCapture), new ChatMessageCache());
    }

    private ReportChatLogMenu menu(ReportData reportData, ChatMessageCache chat) {
        return new ReportChatLogMenu(REPORTER, TARGET, new FakeModlHttpClient(), locale, new FakePlatform(),
                ReportGuiConfig.createDefault(), chat, reportData);
    }

    private static ReportData reportData(boolean chatReport, boolean replayCapture) {
        ReportData reportData = new ReportData("Cheating", chatReport);
        reportData.setReplayOffer(CompletableFuture.completedFuture(replayCapture));
        return reportData;
    }

    private void click(ReportChatLogMenu menu, int slot) {
        menu.registerActionHandlers();
        menu.actionHandler(slot).orElseThrow(AssertionError::new).handle(click());
    }

    private Click click() {
        return new Click(CirrusClickType.LEFT_CLICK,
                new DisplayedMenu(null, null, null, menus, 1L, new AtomicBoolean()), null, 0);
    }

    private static final class RecordingMenus implements MenuBuildService {
        private final List<Menu> opened = new ArrayList<>();
        private int updates;

        @Override
        public DisplayedMenu buildAndOpenMenu(Menu menu, CirrusPlayerWrapper playerWrapper) {
            opened.add(menu);
            return null;
        }

        @Override
        public DisplayedMenu openAndBuildMenu0(Menu menu, CirrusPlayerWrapper playerWrapper) {
            return null;
        }

        @Override
        public void updateMenu(DisplayedMenu displayedMenu) {
            updates++;
        }

        @Override
        public void closeMenu0(DisplayedMenu displayedMenu) {
        }
    }

    private List<String> skullLore(String key) {
        List<String> lines = LegacyLines.of(locale.textLines(key, Collections.singletonMap("player", TARGET.getUsername())));
        return lines.subList(1, lines.size());
    }

    private static String name(CirrusBaseItemStack item) {
        return item.displayName().asLegacyText();
    }

    private static List<String> lore(CirrusBaseItemStack item) {
        return item.lore().stream().map(CirrusChatElement::asLegacyText).collect(Collectors.toList());
    }
}
