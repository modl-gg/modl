package gg.modl.minecraft.core.impl.menus;

import gg.modl.minecraft.core.impl.menus.base.TitledMenu;
import gg.modl.minecraft.core.impl.menus.util.CirrusText;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.actionhandler.ActionHandlers;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.menu.CirrusInventoryType;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.menu.Menus;
import dev.simplix.cirrus.model.CallResult;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.CachedProfile.CooldownReservation;
import gg.modl.minecraft.core.config.ReportGuiConfig;
import gg.modl.minecraft.core.evidence.EvidenceCaptureCoordinator;
import gg.modl.minecraft.core.evidence.ReportVoice;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.impl.menus.util.ReportRenderUtil;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.service.ChatMessageCache;
import gg.modl.minecraft.core.service.ReplayService;
import gg.modl.minecraft.core.service.ReportTicket;
import gg.modl.minecraft.core.service.TicketKind;
import gg.modl.minecraft.core.service.TicketService;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.ApiFailures;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class ReportConfirmMenu extends TitledMenu {
    private static final int TOGGLE_SLOT = 4;
    private static final int REPLAY_SLOT_BESIDE_VOICE = 3;
    private static final int VOICE_SLOT_BESIDE_REPLAY = 5;

    private final AbstractPlayer reporter, target;
    private final ModlHttpClient httpClient;
    private final LocaleManager locale;
    private final Platform platform;
    private final ReportGuiConfig guiConfig;
    private final ChatMessageCache chatMessageCache;
    private final ReportData reportData;

    public ReportConfirmMenu(AbstractPlayer reporter, AbstractPlayer target, ModlHttpClient httpClient,
                              LocaleManager locale, Platform platform,
                              ReportGuiConfig guiConfig, ChatMessageCache chatMessageCache,
                              ReportData reportData) {
        super();
        this.reporter = reporter;
        this.target = target;
        this.httpClient = httpClient;
        this.locale = locale;
        this.platform = platform;
        this.guiConfig = guiConfig;
        this.chatMessageCache = chatMessageCache;
        this.reportData = reportData;

        title(locale.text("messages.report_gui_title", mapOf("player", target.getUsername())));
        type(CirrusInventoryType.GENERIC_9X3);
        buildMenu();
    }

    private void buildMenu() {
        List<ChatText> confirmLore = new ArrayList<>();
        confirmLore.add(locale.text("messages.report_summary_reason", mapOf("reason", String.valueOf(reportData.getReason()))));
        if (reportData.getDetails() != null)
            confirmLore.add(locale.text("messages.report_summary_details", mapOf("details", reportData.getDetails())));
        if (reportData.getChatLog() != null) confirmLore.add(locale.text("messages.report_summary_chat_log"));
        if (reportData.isAttachReplay()) confirmLore.add(locale.text("messages.report_summary_replay"));
        if (reportData.isAttachVoice()) confirmLore.add(locale.text("messages.report_summary_voice"));

        set(CirrusItem.of(
                CirrusItemType.of("minecraft:lime_terracotta"),
                CirrusText.element(locale.text("messages.report_confirm")),
                MenuItems.lore(confirmLore)
        ).slot(11).actionHandler("confirm"));

        CirrusItem confirmHead = ReportRenderUtil.buildTargetHead(locale, platform, target, "messages.report_skull_confirm");
        set(confirmHead.slot(13));

        set(CirrusItem.of(
                CirrusItemType.of("minecraft:red_terracotta"),
                CirrusText.element(locale.text("messages.report_cancel")),
                MenuItems.lore(locale.textLines("messages.report_cancel_lore"))
        ).slot(15).actionHandler("cancel"));

        boolean bothToggles = reportData.isReplayCapture() && reportData.isVoiceCapture();
        if (reportData.isReplayCapture()) {
            boolean replayOn = reportData.isAttachReplay();
            List<ChatText> replayLore = ReportRenderUtil.replayToggleLore(locale, replayOn);
            CirrusItem replayItem = CirrusItem.of(
                    CirrusItemType.of("minecraft:ender_eye"),
                    CirrusText.element(locale.text("messages.report_attach_replay")),
                    MenuItems.lore(replayLore)
            ).slot(bothToggles ? REPLAY_SLOT_BESIDE_VOICE : TOGGLE_SLOT).actionHandler("toggleReplay");
            if (replayOn) replayItem.glow();
            set(replayItem);
        }
        if (reportData.isVoiceCapture()) {
            boolean voiceOn = reportData.isAttachVoice();
            CirrusItem voiceItem = CirrusItem.of(
                    CirrusItemType.of("minecraft:note_block"),
                    CirrusText.element(locale.text("messages.report_attach_voice")),
                    MenuItems.lore(ReportRenderUtil.voiceToggleLore(locale, voiceOn))
            ).slot(bothToggles ? VOICE_SLOT_BESIDE_REPLAY : TOGGLE_SLOT).actionHandler("toggleVoice");
            if (voiceOn) voiceItem.glow();
            set(voiceItem);
        }

        set(MenuItems.backButton().slot(22));
    }

    @Override
    public DisplayedMenu display(CirrusPlayerWrapper player) {
        DisplayedMenu displayed = super.display(player);
        showVoiceToggleWhenOffered(displayed);
        return displayed;
    }

    private void showVoiceToggleWhenOffered(DisplayedMenu displayed) {
        CompletableFuture<Boolean> offer = reportData.getVoiceOffer();
        if (offer.isDone()) return;
        Futures.whenSucceeded(offer, heard -> {
            if (Boolean.TRUE.equals(heard)) platform.runOnMainThread(() -> rebuildIfShowing(displayed));
        }, platform.getLogger());
    }

    private void rebuildIfShowing(DisplayedMenu displayed) {
        if (displayed.closed().get() || Menus.of(reporter.getUuid()).orElse(null) != displayed) return;
        buildMenu();
        displayed.update();
    }

    @Override
    protected void registerActionHandlers() {
        registerActionHandler("confirm", click -> {
            click.clickedMenu().close();
            submitReport();
            return CallResult.DENY_GRABBING;
        });

        registerActionHandler("cancel", click -> {
            click.clickedMenu().close();
            return CallResult.DENY_GRABBING;
        });

        registerActionHandler("toggleReplay", click -> {
            reportData.setAttachReplay(!reportData.isAttachReplay());
            buildMenu();
            return CallResult.DENY_GRABBING;
        });

        registerActionHandler("toggleVoice", click -> {
            reportData.setAttachVoice(!reportData.isAttachVoice());
            buildMenu();
            return CallResult.DENY_GRABBING;
        });

        registerActionHandler("back", click -> {
            ActionHandlers.openMenu(new ReportDetailsMenu(
                    reporter, target, httpClient, locale, platform,
                    guiConfig, chatMessageCache, reportData
            )).handle(click);

            return CallResult.DENY_GRABBING;
        });
    }

    private void submitReport() {
        ReportTicket ticket = ReportTicket.builder()
                .reporter(reporter)
                .target(target)
                .chatReport(reportData.isChatReport())
                .reason(reportData.getReason())
                .details(reportData.getDetails())
                .chatLog(reportData.getChatLog())
                .createdServer(platform.getPlayerServer(reporter.getUuid()))
                .build();
        TicketKind kind = ticket.kind();

        TicketService tickets = PluginServices.ticket();
        CooldownReservation reservation = tickets != null
                ? tickets.reserve(reporter.getUuid(), this::sendMessage, kind)
                : CooldownReservation.untracked();
        if (reservation == null) return;

        sendMessage(locale.text("messages.submitting", mapOf("type", kind.inlineName(locale))));

        CompletableFuture<@Nullable String> replayFuture;
        ReplayService replayService = PluginServices.replay();
        if (reportData.isAttachReplay() && replayService != null && replayService.shouldAttemptCapture(target.getUuid())) {
            replayFuture = replayService.captureReplay(target.getUuid(), target.getUsername());
        } else {
            replayFuture = CompletableFuture.completedFuture(null);
        }
        PluginServices services = PluginServices.get();
        ReportVoice.reported(target.getUuid());
        List<CompletableFuture<VoiceClipOutcome>> voiceClips = reportData.isAttachVoice() && reportData.isVoiceCapture()
                ? ReportVoice.capture(services, reporter.getUuid(), target.getUuid(), target.getUsername())
                : Collections.<CompletableFuture<VoiceClipOutcome>>emptyList();
        EvidenceCaptureCoordinator.Gathering evidence = services.getEvidenceCaptures().gather(replayFuture, voiceClips);

        MenuAsync.consume(platform, reporter.getUuid(), evidence.ready(), captured -> {
            CreateTicketRequest request = ticket.withEvidence(captured).toRequest();

            CompletableFuture<CreateTicketResponse> future = httpClient.createTicket(request);

            future.thenAccept(response -> {
                String ticketId = response.getTicketId();
                if (response.isSuccess() && ticketId != null) {
                    evidence.ticketCreated(ticketId);
                    sendMessage(locale.text("messages.success", mapOf("type", kind.displayName(locale))));
                    sendMessage(locale.text("messages.ticket_id", mapOf("ticketId", ticketId)));

                    if (tickets != null) tickets.sendTicketLink(reporter.getUuid(),
                            locale.text("messages.view_ticket_label"), ticketId, response.getPublicUrl());
                } else {
                    reservation.release();
                    sendMessage(locale.text("messages.failed_submit",
                            mapOf("type", kind.inlineName(locale), "error", locale.sanitizeErrorMessage(response.getMessage()))));
                }
            }).exceptionally(throwable -> {
                reservation.release();
                if (throwable.getCause() instanceof PanelUnavailableException) {
                    sendMessage(ApiFailures.unavailable(locale, (PanelUnavailableException) throwable.getCause()));
                } else {
                    sendMessage(locale.text("messages.failed_submit",
                            mapOf("type", kind.inlineName(locale), "error", locale.sanitizeErrorMessage(throwable.getMessage()))));
                }
                return null;
            });
        });
    }

    private void sendMessage(ChatText message) {
        platform.sendMessage(reporter.getUuid(), message);
    }
}
