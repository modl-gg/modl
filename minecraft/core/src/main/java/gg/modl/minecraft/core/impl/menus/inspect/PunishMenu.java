package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.model.CallResult;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.PunishmentPreviewResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.config.PunishGuiConfig;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.impl.menus.base.BaseInspectMenu;
import gg.modl.minecraft.core.impl.menus.util.CirrusText;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.InspectTabItems.InspectTab;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.impl.menus.util.OffenseLevelText;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.staff.action.StaffRequirements;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import java.util.HashMap;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class PunishMenu extends BaseInspectMenu {
    private static final String PUNISH_KEY = "menus.punish.";

    private List<PunishmentTypesResponse.PunishmentTypeData> punishmentTypes = new ArrayList<>();
    private List<PunishMenuLayout.Placement> placements = new ArrayList<>();
    private final Map<Integer, PunishmentPreviewResponse> previewByOrdinal = new ConcurrentHashMap<>();
    private final PunishGuiConfig guiConfig;
    @Getter private final CompletableFuture<Void> dataFuture;

    private static final int[] GUI_SLOTS = {28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
    private static final int PREVIEW_WINDOW_SIZE = 4;

    public PunishMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                      InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        super(platform, httpClient, viewerUuid, viewerName, target, backAction, InspectTab.PUNISH);

        title(localeManager().text("menus.titles.punish", mapOf("player", targetName)));

        this.guiConfig = PluginServices.guiConfigs().getPunishGuiConfig();

        buildHeader();
        this.dataFuture = loadPunishmentTypes()
                .thenCompose(v -> loadPreviews())
                .thenRun(this::buildPunishmentGrid);
    }

    private CompletableFuture<Void> loadPunishmentTypes() {
        Cache cache = PluginServices.cache();

        List<PunishmentTypesResponse.PunishmentTypeData> cached = cache.getPunishmentTypes();
        if (cached != null) {
            applyPunishmentTypes(cached);
            return CompletableFuture.completedFuture(null);
        }

        return httpClient.getPunishmentTypes().thenAccept(response -> {
            if (response.isSuccess() && response.getData() != null) {
                applyPunishmentTypes(response.getData());
                cache.replacePunishmentTypes(response.getData());
            }
        });
    }

    private void applyPunishmentTypes(List<PunishmentTypesResponse.PunishmentTypeData> data) {
        punishmentTypes = new ArrayList<>(data);
        placements = PunishMenuLayout.arrange(guiConfig, punishmentTypes, PluginServices.cache().getPunishmentTypeItems(), localeManager());
    }

    @Override
    public @Nullable DisplayedMenu display(CirrusPlayerWrapper player) {
        return new StaffViewer(platform, viewerUuid).authorize(StaffRequirements.VIEW_PLAYERS) ? super.display(player) : null;
    }

    private CompletableFuture<Void> loadPreviews() {
        StaffViewer viewer = new StaffViewer(platform, viewerUuid);
        List<Integer> pendingOrdinals = new ArrayList<>();
        for (PunishMenuLayout.Placement placement : placements) {
            int ordinal = placement.getType().getOrdinal();
            if (pendingOrdinals.contains(ordinal) || previewByOrdinal.containsKey(ordinal)) continue;
            if (!viewer.allows(StaffRequirements.applyPunishment(ordinal))) continue;
            pendingOrdinals.add(ordinal);
        }
        return loadPreviewWindow(pendingOrdinals, 0);
    }

    private CompletableFuture<Void> loadPreviewWindow(List<Integer> ordinals, int windowStart) {
        if (windowStart >= ordinals.size()) return CompletableFuture.completedFuture(null);

        int windowEnd = Math.min(windowStart + PREVIEW_WINDOW_SIZE, ordinals.size());
        List<CompletableFuture<Void>> window = new ArrayList<>();
        for (int i = windowStart; i < windowEnd; i++) {
            int ordinal = ordinals.get(i);
            window.add(httpClient.getPunishmentPreview(targetUuid, ordinal).thenAccept(response -> {
                if (response.isSuccess()) previewByOrdinal.put(ordinal, response);
            }).exceptionally(e -> null));
        }
        return CompletableFuture.allOf(window.toArray(new CompletableFuture<?>[0]))
                .thenCompose(v -> loadPreviewWindow(ordinals, windowEnd));
    }

    private void buildPunishmentGrid() {
        StaffViewer viewer = new StaffViewer(platform, viewerUuid);

        for (PunishMenuLayout.Placement placement : placements) {
            int guiSlot = GUI_SLOTS[placement.getSlotNumber() - 1];
            boolean hasPermission = viewer.allows(StaffRequirements.applyPunishment(placement.getType().getOrdinal()));

            if (hasPermission)
                set(createPunishmentTypeItem(placement).slot(guiSlot));
            else
                set(createDisabledPunishmentTypeItem(placement).slot(guiSlot));
        }

        if (placements.isEmpty()) {
            set(MenuItems.localized(CirrusItemType.BARRIER, PUNISH_KEY + "no_types", PUNISH_KEY + "no_types_lore").slot(31));
        }
    }

    private CirrusItem createPunishmentTypeItem(PunishMenuLayout.Placement placement) {
        PunishmentTypesResponse.PunishmentTypeData type = placement.getType();
        List<ChatText> description = new ArrayList<>();
        for (ChatText line : placement.getDescription()) {
            description.add(processPlaceholder(line, type));
        }

        return CirrusItem.of(
                CirrusItemType.of(placement.getItem()),
                CirrusText.element(ChatText.literal(placement.title()).colored(NamedColor.RED)),
                MenuItems.lore(description)
        ).actionHandler("punishType_" + type.getOrdinal());
    }

    private CirrusItem createDisabledPunishmentTypeItem(PunishMenuLayout.Placement placement) {
        return CirrusItem.of(
                CirrusItemType.of(placement.getItem()),
                CirrusText.element(ChatText.literal(placement.title()).colored(NamedColor.GRAY)),
                MenuItems.lore(localeManager().textLines(PUNISH_KEY + "no_permission_lore"))
        );
    }

    private ChatText processPlaceholder(ChatText line, PunishmentTypesResponse.PunishmentTypeData type) {
        LocaleManager locale = localeManager();
        PunishmentPreviewResponse preview = previewByOrdinal.get(type.getOrdinal());
        Object socialStatus;
        Object gameplayStatus;
        Map<String, Object> values = new HashMap<>();
        if (preview != null) {
            socialStatus = OffenseLevelText.of(locale, preview.getSocialStatus());
            gameplayStatus = OffenseLevelText.of(locale, preview.getGameplayStatus());
            values.put("social-points", String.valueOf(preview.getSocialPoints()));
            values.put("gameplay-points", String.valueOf(preview.getGameplayPoints()));
        } else {
            socialStatus = locale.text("general.loading");
            gameplayStatus = socialStatus;
            values.put("social-points", "?");
            values.put("gameplay-points", "?");
        }
        values.put("staff-description", type.getStaffDescription() != null ? type.getStaffDescription() : "");
        values.put("social-status", socialStatus);
        values.put("gameplay-status", gameplayStatus);
        values.put("social-status-line", PunishTypeLore.socialStatusLine(socialStatus, locale));
        values.put("gameplay-status-line", PunishTypeLore.gameplayStatusLine(gameplayStatus, locale));
        values.put("click-hint", PunishTypeLore.clickHint(type, locale));
        return line.withValues(values);
    }

    @Override
    protected void registerActionHandlers() {
        super.registerActionHandlers();

        StaffViewer viewer = new StaffViewer(platform, viewerUuid);
        for (PunishmentTypesResponse.PunishmentTypeData type : punishmentTypes) {
            registerActionHandler("punishType_" + type.getOrdinal(), click -> {
                if (viewer.authorize(StaffRequirements.applyPunishment(type.getOrdinal()))) handlePunishmentType(click, type);
                return CallResult.DENY_GRABBING;
            });
        }
    }

    private void handlePunishmentType(Click click, PunishmentTypesResponse.PunishmentTypeData type) {
        Consumer<CirrusPlayerWrapper> backToPunish = player -> {
            PunishMenu m = new PunishMenu(platform, httpClient, viewerUuid, viewerName, target, backAction);
            MenuAsync.displayWhenLoaded(platform, m.getDataFuture(), player, m::display);
        };

        PunishSeverityMenu severityMenu = new PunishSeverityMenu(platform, httpClient, viewerUuid, viewerName,
                target, type, backAction, backToPunish);
        MenuAsync.displayWhenLoaded(platform, severityMenu.getDataFuture(), click.player(), severityMenu::display);
    }
}
