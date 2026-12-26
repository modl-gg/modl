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
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.config.ReportGuiConfig;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.service.ReplayCaptureResult;
import gg.modl.minecraft.core.service.ReplayCaptureStatus;
import gg.modl.minecraft.core.service.ReplayRecordingResult;
import gg.modl.minecraft.core.service.ReplayService;
import gg.modl.minecraft.core.service.TicketService;
import gg.modl.minecraft.core.support.FakeCirrusPlayerWrapper;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceBufferRank;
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
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportConfirmMenuTest {
    private static final AbstractPlayer REPORTER =
            new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174700"), "Reporter", true);
    private static final AbstractPlayer TARGET =
            new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174701"), "Target", true);
    private static final int MENU_SLOTS = 27, CONFIRM_SLOT = 11;

    private final DisplayingMenus menus = new DisplayingMenus();
    private final FakePlatform platform = new FakePlatform().register(REPORTER);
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
        Menus.remove(REPORTER.getUuid());
        CirrusServiceRegistry.unregister(MenuBuildService.class, menus);
        PluginServices.uninstall(services);
    }

    @Test
    void aVoiceOfferThatArrivesWhileTheMenuIsOpenAddsItsToggleBesideTheOneReplayToggle() {
        CompletableFuture<Boolean> offer = new CompletableFuture<>();
        ReportData reportData = new ReportData("Cheating", false);
        reportData.setReplayOffer(CompletableFuture.completedFuture(true));
        reportData.setVoiceOffer(offer);
        ReportConfirmMenu menu = menu(reportData);
        menu.display(new FakeCirrusPlayerWrapper(REPORTER.getUuid()));
        assertEquals(Collections.singletonList(ReportConfirmMenu.REPLAY_SLOT), slotsOf(menu, "toggleReplay"));
        assertEquals(Collections.<Integer>emptyList(), slotsOf(menu, "toggleVoice"));

        offer.complete(true);

        assertEquals(1, menus.updates);
        assertEquals(Collections.singletonList(ReportConfirmMenu.REPLAY_SLOT), slotsOf(menu, "toggleReplay"));
        assertEquals(Collections.singletonList(ReportConfirmMenu.VOICE_SLOT), slotsOf(menu, "toggleVoice"));
    }

    @Test
    void aReplayOfferThatArrivesWhileTheMenuIsOpenAddsItsToggle() {
        CompletableFuture<Boolean> offer = new CompletableFuture<>();
        ReportData reportData = new ReportData("Cheating", false);
        reportData.setReplayOffer(offer);
        ReportConfirmMenu menu = menu(reportData);
        menu.display(new FakeCirrusPlayerWrapper(REPORTER.getUuid()));
        assertEquals(Collections.<Integer>emptyList(), slotsOf(menu, "toggleReplay"));

        offer.complete(true);

        assertEquals(1, menus.updates);
        assertEquals(Collections.singletonList(ReportConfirmMenu.REPLAY_SLOT), slotsOf(menu, "toggleReplay"));
    }

    @Test
    void anOfferThatArrivedBetweenBuildingAndOpeningTheMenuStillAddsItsToggle() {
        CompletableFuture<Boolean> offer = new CompletableFuture<>();
        ReportData reportData = new ReportData("Cheating", false);
        reportData.setReplayOffer(offer);
        ReportConfirmMenu menu = menu(reportData);

        offer.complete(true);
        menu.display(new FakeCirrusPlayerWrapper(REPORTER.getUuid()));

        assertEquals(Collections.singletonList(ReportConfirmMenu.REPLAY_SLOT), slotsOf(menu, "toggleReplay"));
    }

    @Test
    void confirmingSubmitsTheReportOnceAndKeepsTheTargetsVoiceBeforeTheEvidenceIsGathered() {
        List<String> steps = new ArrayList<>();
        CompletableFuture<String> replayFile = new CompletableFuture<>();
        TicketBackend backend = new TicketBackend(steps);
        services.setTicketService(new TicketService(PluginServices.cache().getCooldowns(),
                TestHttpClients.connected(backend), platform, locale));
        services.setReplayService(new CapturingReplayService(steps, replayFile));
        services.setVoiceCaptureService(new RaisingVoiceCapture(steps));
        ReportData reportData = new ReportData("Cheating", false);
        reportData.setDetails("flies over the wall");
        reportData.setReplayOffer(CompletableFuture.completedFuture(true));
        reportData.setAttachReplay(true);

        confirm(menu(reportData));
        assertEquals(Arrays.asList("raised", "replay"), steps);
        replayFile.complete("replay-1");

        assertEquals(Arrays.asList("raised", "replay", "ticket"), steps);
        assertEquals("replay-1", backend.request.getReplayUrl());
        assertTrue(backend.request.getDescription().contains("flies over the wall"), backend.request.getDescription());

        confirm(menu(reportData));
        assertEquals(3, steps.size());
    }

    @Test
    void aReplayTheMenuDidNotOfferIsNotCaptured() {
        List<String> steps = new ArrayList<>();
        services.setTicketService(new TicketService(PluginServices.cache().getCooldowns(),
                TestHttpClients.connected(new TicketBackend(steps)), platform, locale));
        services.setReplayService(new CapturingReplayService(steps, new CompletableFuture<>()));
        ReportData reportData = new ReportData("Cheating", false);
        reportData.setAttachReplay(true);

        confirm(menu(reportData));

        assertEquals(Collections.singletonList("ticket"), steps);
    }

    @Test
    void aMenuLeftOpenWhileModlStoppedSaysThatModlIsNotRunning() {
        confirm(menu(new ReportData("Cheating", false)));

        assertEquals(locale.text("api_errors.startup_failed").legacyText(), platform.lastMessage());
    }

    @Test
    void clickingAToggleRedrawsTheOpenMenu() {
        ReportData reportData = new ReportData("Cheating", false);
        reportData.setReplayOffer(CompletableFuture.completedFuture(true));
        reportData.setVoiceOffer(CompletableFuture.completedFuture(true));
        ReportConfirmMenu menu = menu(reportData);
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

    private ReportConfirmMenu menu(ReportData reportData) {
        return new ReportConfirmMenu(REPORTER, TARGET, new FakeModlHttpClient(), locale, platform,
                ReportGuiConfig.createDefault(), new ChatMessageCache(), reportData);
    }

    private void confirm(ReportConfirmMenu menu) {
        menu.registerActionHandlers();
        DisplayedMenu displayed = menu.display(new FakeCirrusPlayerWrapper(REPORTER.getUuid()));
        menu.actionHandler(CONFIRM_SLOT).orElseThrow(AssertionError::new)
                .handle(new Click(CirrusClickType.LEFT_CLICK, displayed, null, CONFIRM_SLOT));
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

    private static final class TicketBackend extends FakeModlHttpClient {
        private final List<String> steps;
        private CreateTicketRequest request;

        private TicketBackend(List<String> steps) {
            this.steps = steps;
        }

        @Override
        public CompletableFuture<CreateTicketResponse> createTicket(CreateTicketRequest request) {
            this.request = request;
            steps.add("ticket");
            return new CompletableFuture<>();
        }
    }

    private static final class CapturingReplayService implements ReplayService {
        private final List<String> steps;
        private final CompletableFuture<String> replayFile;

        private CapturingReplayService(List<String> steps, CompletableFuture<String> replayFile) {
            this.steps = steps;
            this.replayFile = replayFile;
        }

        @Override
        public ReplayCaptureStatus getReplayStatus(UUID playerUuid) {
            return ReplayCaptureStatus.OK;
        }

        @Override
        public CompletableFuture<String> captureReplay(UUID targetUuid, String targetName) {
            steps.add("replay");
            return replayFile;
        }

        @Override
        public CompletableFuture<ReplayCaptureResult> captureReplayResult(UUID targetUuid, String targetName) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> startRecording(UUID targetUuid, String targetName) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> stopRecording(UUID targetUuid, String targetName) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> recordingStatus(UUID targetUuid, String targetName) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class RaisingVoiceCapture implements VoiceCaptureService {
        private final List<String> steps;

        private RaisingVoiceCapture(List<String> steps) {
            this.steps = steps;
        }

        @Override
        public CompletableFuture<Boolean> offersVoiceCapture(UUID reporter, UUID target) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public CompletableFuture<VoiceBufferState> bufferState(UUID target) {
            return CompletableFuture.completedFuture(VoiceBufferState.UNKNOWN);
        }

        @Override
        public void raiseBuffering(UUID target, VoiceBufferRank rank) {
            steps.add("raised");
        }

        @Override
        public List<CompletableFuture<VoiceClipOutcome>> captureVoice(VoiceCaptureOrder order) {
            throw new UnsupportedOperationException();
        }
    }
}
