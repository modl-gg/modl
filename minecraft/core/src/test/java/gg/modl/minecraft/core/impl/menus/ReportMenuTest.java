package gg.modl.minecraft.core.impl.menus;

import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.menu.Menu;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.service.CirrusServiceRegistry;
import dev.simplix.cirrus.service.MenuBuildService;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.config.ReportGuiConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.service.ReplayCaptureResult;
import gg.modl.minecraft.core.service.ReplayCaptureStatus;
import gg.modl.minecraft.core.service.ReplayRecordingOutcome;
import gg.modl.minecraft.core.service.ReplayRecordingResult;
import gg.modl.minecraft.core.service.ReplayService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.text.NamedColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportMenuTest {
    private static final AbstractPlayer REPORTER =
            new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174600"), "Reporter", true);
    private static final AbstractPlayer TARGET =
            new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174601"), "Target", true);
    private static final int CHEATING_SLOT = 23, CHAT_ABUSE_SLOT = 20, INFO_SLOT = 48;

    private final RecordingMenus menus = new RecordingMenus();
    private LocaleManager locale;
    private PluginServices services;

    @BeforeEach
    void installServices() {
        locale = new LocaleManager();
        services = TestPluginServices.install(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), locale);
        CirrusServiceRegistry.register(MenuBuildService.class, menus);
    }

    @AfterEach
    void unregisterMenus() {
        services.setReplayService(null);
        CirrusServiceRegistry.unregister(MenuBuildService.class, menus);
    }

    @Test
    void aReplayCategoryOffersTheCaptureWhileTheReportedPlayerIsRecorded() {
        services.setReplayService(new StatusReplayService(ReplayCaptureStatus.OK));

        chooseCheating();

        ReportChatLogMenu evidence = assertInstanceOf(ReportChatLogMenu.class, lastOpened());
        assertEquals(locale.text("messages.report_capture_replay").legacyText(),
                evidence.get(11).displayName().asLegacyText());
    }

    @Test
    void aReplayCategorySkipsTheCaptureWhileTheReportedPlayerIsNotRecorded() {
        services.setReplayService(new StatusReplayService(ReplayCaptureStatus.NO_ACTIVE_RECORDING));

        chooseCheating();

        assertInstanceOf(ReportDetailsMenu.class, lastOpened());
    }

    @Test
    void aReplayCategorySkipsTheCaptureWithoutAReplayService() {
        chooseCheating();

        assertInstanceOf(ReportDetailsMenu.class, lastOpened());
    }

    @Test
    void aReplayCategorySkipsTheCaptureWhenThePlayersServerIsNotConnected() {
        services.setReplayService(new StatusReplayService(ReplayCaptureStatus.NO_SERVER_CONNECTED));

        chooseCheating();

        assertInstanceOf(ReportDetailsMenu.class, lastOpened());
        assertFalse(menus.opened.stream().anyMatch(ReportChatLogMenu.class::isInstance));
    }

    @Test
    void aReplayOfferThatIsStillOpenNeverHoldsTheReporterUp() {
        StatusReplayService replays = new StatusReplayService(ReplayCaptureStatus.OK);
        replays.offer = new CompletableFuture<>();
        services.setReplayService(replays);

        chooseCheating();

        assertInstanceOf(ReportDetailsMenu.class, lastOpened());
    }

    @Test
    void aFailedReplayOfferCountsAsNoOffer() {
        StatusReplayService replays = new StatusReplayService(ReplayCaptureStatus.OK);
        replays.offer = new CompletableFuture<>();
        replays.offer.completeExceptionally(new IllegalStateException("not connected"));
        services.setReplayService(replays);

        chooseCheating();

        assertInstanceOf(ReportDetailsMenu.class, lastOpened());
    }

    @Test
    void theReplayIsAskedForOncePerOpenedMenu() {
        StatusReplayService replays = new StatusReplayService(ReplayCaptureStatus.OK);
        services.setReplayService(replays);
        ReportMenu menu = menu();

        choose(menu, CHEATING_SLOT);
        choose(menu, CHEATING_SLOT);

        assertEquals(1, replays.offersAsked);
    }

    @Test
    void theCategoriesAndTheInfoItemFollowTheServersLocale() {
        LocaleManager german = new LocaleManager("de_DE");

        ReportMenu menu = new ReportMenu(REPORTER, TARGET, new FakeModlHttpClient(), german, new FakePlatform(),
                ReportGuiConfig.createDefault(), new ChatMessageCache());

        assertEquals(NamedColor.RED.legacy() + "Chat-Missbrauch", menu.get(CHAT_ABUSE_SLOT).displayName().asLegacyText());
        assertTrue(menu.get(CHAT_ABUSE_SLOT).lore().stream()
                .anyMatch(line -> line.asLegacyText().contains("Klicken zum Melden")));
        assertEquals(german.text("messages.report_info_title").legacyText(), menu.get(INFO_SLOT).displayName().asLegacyText());
    }

    private void chooseCheating() {
        choose(menu(), CHEATING_SLOT);
    }

    private ReportMenu menu() {
        ReportMenu menu = new ReportMenu(REPORTER, TARGET, new FakeModlHttpClient(), locale, new FakePlatform(),
                ReportGuiConfig.createDefault(), new ChatMessageCache());
        menu.registerActionHandlers();
        return menu;
    }

    private void choose(ReportMenu menu, int slot) {
        menu.actionHandler(slot).orElseThrow(AssertionError::new).handle(click());
    }

    private Menu lastOpened() {
        return menus.opened.get(menus.opened.size() - 1);
    }

    private Click click() {
        return new Click(CirrusClickType.LEFT_CLICK,
                new DisplayedMenu(null, null, null, menus, 1L, new AtomicBoolean()), null, 0);
    }

    private static final class RecordingMenus implements MenuBuildService {
        private final List<Menu> opened = new ArrayList<>();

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
        }

        @Override
        public void closeMenu0(DisplayedMenu displayedMenu) {
        }
    }

    private static final class StatusReplayService implements ReplayService {
        private final ReplayCaptureStatus status;
        private CompletableFuture<Boolean> offer;
        private int offersAsked;

        private StatusReplayService(ReplayCaptureStatus status) {
            this.status = status;
        }

        @Override
        public CompletableFuture<ReplayCaptureResult> captureReplayResult(UUID targetUuid, String targetName) {
            return CompletableFuture.completedFuture(ReplayCaptureResult.noActiveRecording());
        }

        @Override
        public CompletableFuture<Boolean> offersCapture(UUID playerUuid, String playerName) {
            offersAsked++;
            return offer != null ? offer : ReplayService.super.offersCapture(playerUuid, playerName);
        }

        @Override
        public ReplayCaptureStatus getReplayStatus(UUID playerUuid) {
            return status;
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> startRecording(UUID targetUuid, String targetName) {
            return CompletableFuture.completedFuture(ReplayRecordingResult.of(ReplayRecordingOutcome.NOT_AVAILABLE));
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> stopRecording(UUID targetUuid, String targetName) {
            return CompletableFuture.completedFuture(ReplayRecordingResult.of(ReplayRecordingOutcome.NOT_AVAILABLE));
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> recordingStatus(UUID targetUuid, String targetName) {
            return CompletableFuture.completedFuture(ReplayRecordingResult.of(ReplayRecordingOutcome.NOT_AVAILABLE));
        }
    }
}
