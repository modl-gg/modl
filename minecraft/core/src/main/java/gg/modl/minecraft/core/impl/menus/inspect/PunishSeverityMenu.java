package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.model.CallResult;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.request.PunishmentCreateRequest;
import gg.modl.minecraft.api.http.response.PunishmentPreviewResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.impl.menus.LinkReportsMenu;
import gg.modl.minecraft.core.impl.menus.base.BaseInspectMenu;
import gg.modl.minecraft.core.impl.menus.base.InspectChrome;
import gg.modl.minecraft.core.impl.menus.util.CirrusText;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.impl.menus.util.OffenseLevelText;
import gg.modl.minecraft.core.impl.menus.util.ReportResolution;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.punishment.PunishmentKindText;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.ApiFailures;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class PunishSeverityMenu extends BaseInspectMenu {
    private static final int SEVERITY_LEVEL_LENIENT = 0, SEVERITY_LEVEL_REGULAR = 1, SEVERITY_LEVEL_AGGRAVATED = 2;
    private static final String SEVERITY_KEY = "menus.punish_severity.";

    private final PunishmentTypesResponse.PunishmentTypeData punishmentType;
    private final @Nullable Consumer<CirrusPlayerWrapper> menuBackAction, rootBackAction;
    private final PunishmentOptions options;
    private @Nullable PunishmentPreviewResponse previewData;
    @Getter private final CompletableFuture<Void> dataFuture;

    @Value
    @With
    public static class PunishmentOptions {
        boolean silent;
        boolean altBlocking;
        boolean statWipe;
        List<String> linkedReportIds;
        @Nullable Boolean voiceMute;

        static PunishmentOptions defaults() {
            return new PunishmentOptions(false, false, false, new ArrayList<>(), null);
        }

        boolean mutesVoice(boolean byDefault) {
            return voiceMute != null ? voiceMute : byDefault;
        }
    }

    public PunishSeverityMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                               InspectContext target, PunishmentTypesResponse.PunishmentTypeData punishmentType,
                               @Nullable Consumer<CirrusPlayerWrapper> rootBackAction, @Nullable Consumer<CirrusPlayerWrapper> menuBackAction) {
        this(platform, httpClient, viewerUuid, viewerName, target, punishmentType, rootBackAction, menuBackAction, PunishmentOptions.defaults());
    }

    public PunishSeverityMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                               InspectContext target, PunishmentTypesResponse.PunishmentTypeData punishmentType,
                               @Nullable Consumer<CirrusPlayerWrapper> rootBackAction, @Nullable Consumer<CirrusPlayerWrapper> menuBackAction,
                               PunishmentOptions options) {
        super(platform, httpClient, viewerUuid, viewerName, target, menuBackAction, rootBackAction);
        this.punishmentType = punishmentType;
        this.menuBackAction = menuBackAction;
        this.rootBackAction = rootBackAction;
        this.options = options;

        title(localeManager().text("menus.titles.punish_type", mapOf("type", String.valueOf(punishmentType.getName()))));

        this.dataFuture = loadPreviewData().thenRun(this::buildMenu);
    }

    private CompletableFuture<Void> loadPreviewData() {
        return httpClient.getPunishmentPreview(targetUuid, punishmentType.getOrdinal()).thenAccept(response -> {
            if (response.isSuccess()) {
                this.previewData = response;
            }
        }).exceptionally(e -> null);
    }

    private void buildMenu() {
        buildHeader();

        Boolean singleSeverity = punishmentType.getSingleSeverityPunishment();
        Boolean permUsername = punishmentType.getPermanentUntilUsernameChange();
        Boolean permSkin = punishmentType.getPermanentUntilSkinChange();

        boolean isSingleType = (singleSeverity != null && singleSeverity) ||
                               (permUsername != null && permUsername) ||
                               (permSkin != null && permSkin);

        if (isSingleType)
            buildSingleSeverityLayout();
        else
            buildMultiSeverityLayout();

        buildToggleButtons();
    }

    private void buildSingleSeverityLayout() {
        LocaleManager locale = localeManager();
        PunishmentPreviewResponse.SeverityPreview preview = previewData != null ?
                previewData.getSingleSeverity() : null;

        boolean restrictedUntilUsername = Boolean.TRUE.equals(punishmentType.getPermanentUntilUsernameChange());
        boolean restrictedUntilSkin = Boolean.TRUE.equals(punishmentType.getPermanentUntilSkinChange());

        List<ChatText> lore = new ArrayList<>();

        if (!restrictedUntilUsername && !restrictedUntilSkin && preview != null) {
            lore.addAll(previewLines(locale, preview));
        }

        if (restrictedUntilUsername) {
            lore.addAll(locale.textLines(SEVERITY_KEY + "restricted_until_username"));
            lore.add(ChatText.empty());
        } else if (restrictedUntilSkin) {
            lore.addAll(locale.textLines(SEVERITY_KEY + "restricted_until_skin"));
            lore.add(ChatText.empty());
        }

        lore.add(locale.text(SEVERITY_KEY + (options.isSilent() ? "single_click_to_issue_silent" : "single_click_to_issue")));

        set(CirrusItem.of(
                CirrusItemType.YELLOW_WOOL,
                CirrusText.element(locale.text(SEVERITY_KEY + "issue_punishment")),
                MenuItems.lore(lore)
        ).slot(31).actionHandler("issueSingle"));
    }

    private void buildMultiSeverityLayout() {
        set(createSeverityButton("lenient", CirrusItemType.LIME_WOOL,
                previewData != null ? previewData.getLenient() : null, "issueLenient", MenuSlots.SEVERITY_LENIENT));

        set(createSeverityButton("regular", CirrusItemType.YELLOW_WOOL,
                previewData != null ? previewData.getRegular() : null, "issueRegular", MenuSlots.SEVERITY_REGULAR));

        set(createSeverityButton("aggravated", CirrusItemType.RED_WOOL,
                previewData != null ? previewData.getAggravated() : null, "issueAggravated", MenuSlots.SEVERITY_AGGRAVATED));
    }

    private CirrusItem createSeverityButton(String severity, CirrusItemType itemType,
                                             PunishmentPreviewResponse.@Nullable SeverityPreview preview, String action, int slot) {
        LocaleManager locale = localeManager();
        String severityKey = SEVERITY_KEY + "severities." + severity;
        List<ChatText> lore = new ArrayList<>();

        if (preview != null) {
            lore.addAll(previewLines(locale, preview));
        }

        lore.add(locale.text(SEVERITY_KEY + (options.isSilent() ? "click_to_issue_silent" : "click_to_issue")));

        return CirrusItem.of(
                itemType,
                CirrusText.element(locale.text(severityKey + ".title")),
                MenuItems.lore(lore)
        ).slot(slot).actionHandler(action);
    }

    private List<ChatText> previewLines(LocaleManager locale, PunishmentPreviewResponse.SeverityPreview preview) {
        List<ChatText> lines = new ArrayList<>();
        lines.add(locale.text(SEVERITY_KEY + (preview.isPermanent() ? "preview_duration_permanent" : "preview_duration"),
                mapOf("duration", String.valueOf(preview.getDurationFormatted()))));
        lines.add(locale.text(SEVERITY_KEY + "preview_type", mapOf("type", PunishmentKindText.ofWord(locale, preview.getPunishmentType()))));
        lines.add(locale.text(SEVERITY_KEY + "preview_points", mapOf("points", String.valueOf(preview.getPoints()))));
        lines.add(ChatText.empty());

        PunishmentPreviewResponse response = previewData;
        if (response != null) {
            lines.add(offenderLevelLine(locale, response, preview));
            lines.add(ChatText.empty());
        }
        return lines;
    }

    private ChatText offenderLevelLine(LocaleManager locale, PunishmentPreviewResponse response,
                                     PunishmentPreviewResponse.SeverityPreview preview) {
        boolean social = "Social".equalsIgnoreCase(punishmentType.getCategory());
        String current = social ? response.getSocialStatus() : response.getGameplayStatus();
        String next = social ? preview.getNewSocialStatus() : preview.getNewGameplayStatus();
        return locale.text(SEVERITY_KEY + "offender_level", mapOf(
                "current", OffenseLevelText.of(locale, current),
                "next", OffenseLevelText.of(locale, next)));
    }

    private void buildToggleButtons() {
        LocaleManager locale = localeManager();
        StaffViewer viewer = new StaffViewer(platform, viewerUuid);
        if (viewer.allows(StaffRequirements.VIEW_TICKETS) && viewer.allows(StaffRequirements.CLOSE_REPORTS)) {
            buildLinkReportsButton(locale);
        }

        set(toggleItem(locale, "silent_mode", options.isSilent(),
                options.isSilent() ? CirrusItemType.LIME_DYE : CirrusItemType.GRAY_DYE, "silent_on", "silent_off")
                .slot(MenuSlots.SEVERITY_SILENT).actionHandler("toggleSilent"));

        if (Boolean.TRUE.equals(punishmentType.getCanBeAltBlocking())) {
            set(toggleItem(locale, "alt_blocking", options.isAltBlocking(),
                    options.isAltBlocking() ? CirrusItemType.TORCH : CirrusItemType.REDSTONE_TORCH,
                    "alt_blocking_on", "alt_blocking_off")
                    .slot(MenuSlots.SEVERITY_ALT_BLOCK).actionHandler("toggleAltBlock"));
        }

        if (Boolean.TRUE.equals(punishmentType.getCanBeStatWiping())) {
            set(toggleItem(locale, "stat_wipe", options.isStatWipe(),
                    options.isStatWipe() ? CirrusItemType.EXPERIENCE_BOTTLE : CirrusItemType.GLASS_BOTTLE,
                    "stat_wipe_on", "stat_wipe_off")
                    .slot(MenuSlots.SEVERITY_STAT_WIPE).actionHandler("toggleStatWipe"));
        }

        Boolean voiceToggleDefault = punishmentType.getVoiceToggleDefault();
        if (voiceToggleDefault != null) {
            boolean voiceMute = options.mutesVoice(voiceToggleDefault);
            set(toggleItem(locale, "voice_mute", voiceMute,
                    voiceMute ? CirrusItemType.REDSTONE : CirrusItemType.GRAY_DYE, "voice_mute_on", "voice_mute_off")
                    .slot(MenuSlots.SEVERITY_VOICE_MUTE).actionHandler("toggleVoiceMute"));
        }
    }

    private void buildLinkReportsButton(LocaleManager locale) {
        List<String> linkedReportIds = options.getLinkedReportIds();
        ChatText linkTitle = linkedReportIds.isEmpty()
                ? locale.text(SEVERITY_KEY + "link_reports")
                : locale.text(SEVERITY_KEY + "link_reports_selected", mapOf("count", String.valueOf(linkedReportIds.size())));
        List<ChatText> linkLore;
        if (linkedReportIds.isEmpty()) {
            linkLore = listOf(locale.text(SEVERITY_KEY + "select_reports"));
        } else {
            List<ChatText> linked = new ArrayList<>();
            linked.add(locale.text(SEVERITY_KEY + "linked_reports_header"));
            for (String reportId : linkedReportIds) {
                linked.add(locale.text(SEVERITY_KEY + "linked_report_entry", mapOf("id", reportId)));
            }
            linkLore = MenuItems.loreSections(linked, listOf(locale.text(SEVERITY_KEY + "modify_selection")));
        }
        set(CirrusItem.of(
                CirrusItemType.BOOK,
                CirrusText.element(linkTitle),
                MenuItems.lore(linkLore)
        ).slot(MenuSlots.SEVERITY_LINK_REPORTS).actionHandler("linkReports"));
    }

    private CirrusItem toggleItem(LocaleManager locale, String toggleKey, boolean enabled, CirrusItemType itemType,
                                  String enabledKey, String disabledKey) {
        ChatText state = locale.text(enabled ? "menus.common.enabled" : "menus.common.disabled");
        List<ChatText> lore = MenuItems.loreSections(
                listOf(locale.text(SEVERITY_KEY + (enabled ? enabledKey : disabledKey))),
                listOf(locale.text(MenuItems.CLICK_TO_TOGGLE)));
        return CirrusItem.of(
                itemType,
                CirrusText.element(locale.text(SEVERITY_KEY + toggleKey, mapOf("state", state))),
                MenuItems.lore(lore)
        );
    }

    @Override
    protected void registerActionHandlers() {
        super.registerActionHandlers();

        registerActionHandler("issueSingle", click -> {
            issuePunishment(click, SEVERITY_LEVEL_REGULAR);
            return CallResult.DENY_GRABBING;
        });
        registerActionHandler("issueLenient", click -> {
            issuePunishment(click, SEVERITY_LEVEL_LENIENT);
            return CallResult.DENY_GRABBING;
        });
        registerActionHandler("issueRegular", click -> {
            issuePunishment(click, SEVERITY_LEVEL_REGULAR);
            return CallResult.DENY_GRABBING;
        });
        registerActionHandler("issueAggravated", click -> {
            issuePunishment(click, SEVERITY_LEVEL_AGGRAVATED);
            return CallResult.DENY_GRABBING;
        });

        registerActionHandler("toggleSilent", this::handleToggleSilent);
        registerActionHandler("toggleAltBlock", this::handleToggleAltBlock);
        registerActionHandler("toggleStatWipe", this::handleToggleStatWipe);
        registerActionHandler("toggleVoiceMute", this::handleToggleVoiceMute);

        registerActionHandler("linkReports", click -> {
            handleLinkReports(click);
            return CallResult.DENY_GRABBING;
        });
    }

    private void issuePunishment(Click click, int severityLevel) {
        boolean silentMode = options.isSilent();
        boolean altBlocking = options.isAltBlocking();
        boolean statWipe = options.isStatWipe();
        List<String> linkedReportIds = options.getLinkedReportIds();
        StaffViewer viewer = new StaffViewer(platform, viewerUuid);
        if (!linkedReportIds.isEmpty() && !viewer.authorize(StaffRequirements.CLOSE_REPORTS)) return;

        viewer.promptOptionalFromMenu(click,
                StaffRequirements.applyPunishment(punishmentType.getOrdinal()),
                localeManager().text(SEVERITY_KEY + "reason_prompt", mapOf("player", targetName)),
                (issuer, reason) -> {
                    Optional<AuthorizedStaff> reportCloser = linkedReportIds.isEmpty()
                            ? Optional.empty() : viewer.authorizeAs(StaffRequirements.CLOSE_REPORTS);
                    if (!linkedReportIds.isEmpty() && !reportCloser.isPresent()) return;

                    String severityStr = severityLevel == SEVERITY_LEVEL_LENIENT ? "lenient"
                            : severityLevel == SEVERITY_LEVEL_REGULAR ? "regular" : "aggravated";

                    Map<String, Object> data = new HashMap<>();
                    data.put("altBlocking", altBlocking);
                    data.put(Punishment.DATA_KEY_WIPE_AFTER_EXPIRY, statWipe);
                    data.put("silent", silentMode);
                    data.put("issuedServer", platform.getPlayerServer(viewerUuid));
                    Boolean voiceMute = options.getVoiceMute();
                    if (voiceMute != null && punishmentType.getVoiceToggleDefault() != null) {
                        data.put(Punishment.DATA_KEY_VOICE_MUTE, voiceMute);
                    }

                    PunishmentCreateRequest request = new PunishmentCreateRequest(
                            targetUuid.toString(),
                            viewerName,
                            issuer.actionIssuer(),
                            reason,
                            severityStr,
                            null,
                            punishmentType.getOrdinal(),
                            null,
                            data,
                            Collections.emptyList(),
                            linkedReportIds
                    );

                    httpClient.createPunishmentWithResponse(request).thenAccept(response -> {
                        if (response.isSuccess()) {
                            LocaleManager localeManager = PluginServices.locale();

                            ChatText successMessage = localeManager.punishment()
                                .type(ChatText.literal(punishmentType.getName()))
                                .target(targetName)
                                .punishmentId(response.getPunishmentId())
                                .get("general.punishment_issued");
                            sendMessage(successMessage);

                            if (response.getPunishmentId() != null) {
                                platform.runOnMainThread(() -> PluginServices.punishmentActions().sendPunishmentActions(viewerUuid, response.getPunishmentId()));
                            }

                            reportCloser.ifPresent(closer -> MenuAsync.afterSave(platform, viewerUuid,
                                    ReportResolution.resolveLinked(httpClient, linkedReportIds, viewerName,
                                            response.getPunishmentId(), closer.actionIssuer(), this::sendMessage)));
                        } else {
                            sendMessage(PluginServices.locale().text(SEVERITY_KEY + "issue_failed",
                                    mapOf("error", String.valueOf(response.getMessage()))));
                        }
                    }).exceptionally(e -> {
                        sendMessage(ApiFailures.describe(localeManager(), SEVERITY_KEY + "issue_failed", e));
                        return null;
                    });
                },
                () -> {
                    sendMessage(localeManager().text(SEVERITY_KEY + "cancelled"));
                    display(click.player());
                }
        );
    }

    private void handleToggleSilent(Click click) {
        rebuildWith(click.player(), options.withSilent(!options.isSilent()));
    }

    private void handleToggleAltBlock(Click click) {
        rebuildWith(click.player(), options.withAltBlocking(!options.isAltBlocking()));
    }

    private void handleToggleStatWipe(Click click) {
        rebuildWith(click.player(), options.withStatWipe(!options.isStatWipe()));
    }

    private void handleToggleVoiceMute(Click click) {
        Boolean voiceToggleDefault = punishmentType.getVoiceToggleDefault();
        if (voiceToggleDefault == null) return;
        rebuildWith(click.player(), options.withVoiceMute(!options.mutesVoice(voiceToggleDefault)));
    }

    private void rebuildWith(CirrusPlayerWrapper player, PunishmentOptions options) {
        PunishSeverityMenu m = new PunishSeverityMenu(platform, httpClient, viewerUuid, viewerName, target, punishmentType,
                rootBackAction, menuBackAction, options);
        MenuAsync.displayWhenLoaded(platform, m.getDataFuture(), player, m::display);
    }

    private void handleLinkReports(Click click) {
        StaffViewer viewer = new StaffViewer(platform, viewerUuid);
        if (!viewer.authorize(StaffRequirements.VIEW_TICKETS) || !viewer.authorize(StaffRequirements.CLOSE_REPORTS)) return;
        Set<String> preSelected = new HashSet<>(options.getLinkedReportIds());
        Consumer<Set<String>> onComplete = selectedIds ->
                rebuildWith(click.player(), options.withLinkedReportIds(new ArrayList<>(selectedIds)));

        Consumer<CirrusPlayerWrapper> backToSeverity = player ->
                rebuildWith(player, options);

        LinkReportsMenu linkMenu = new LinkReportsMenu(platform, httpClient, viewerUuid, viewerName,
                new InspectChrome(platform, httpClient, viewerUuid, viewerName, target, rootBackAction, null),
                targetAccount, preSelected, backToSeverity, onComplete);
        MenuAsync.displayWhenLoaded(platform, linkMenu.getDataFuture(), click.player(), linkMenu::display);
    }
}
