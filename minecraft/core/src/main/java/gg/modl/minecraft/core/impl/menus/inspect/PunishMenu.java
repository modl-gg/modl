package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.api.http.response.PlayerStandingResponse;
import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.model.CallResult;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.config.PunishGuiConfig;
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
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class PunishMenu extends BaseInspectMenu {
    private static final String PUNISH_KEY = "menus.punish.";
    private static final String UNKNOWN_POINTS = "?";

    private List<PunishmentTypesResponse.PunishmentTypeData> punishmentTypes = new ArrayList<>();
    private List<PunishMenuLayout.Placement> placements = new ArrayList<>();
    private volatile @Nullable PlayerStandingResponse standing;
    private final PunishGuiConfig guiConfig;
    @Getter private final CompletableFuture<Void> dataFuture;

    private static final int[] GUI_SLOTS = {28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};

    public PunishMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                      InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        super(platform, httpClient, viewerUuid, viewerName, target, backAction, InspectTab.PUNISH);

        title(localeManager().text("menus.titles.punish", mapOf("player", targetName)));

        this.guiConfig = PluginServices.guiConfigs().getPunishGuiConfig();

        buildHeader();
        this.dataFuture = PluginServices.punishmentTypes().load(httpClient)
                .thenAccept(this::applyPunishmentTypes)
                .thenCompose(v -> loadStanding())
                .thenRun(this::buildPunishmentGrid);
    }

    private void applyPunishmentTypes(List<PunishmentTypesResponse.PunishmentTypeData> data) {
        punishmentTypes = new ArrayList<>(data);
        placements = PunishMenuLayout.arrange(guiConfig, punishmentTypes, PluginServices.cache().getPunishmentTypeItems(), localeManager());
    }

    @Override
    public @Nullable DisplayedMenu display(CirrusPlayerWrapper player) {
        return new StaffViewer(platform, viewerUuid).authorize(StaffRequirements.VIEW_PLAYERS) ? super.display(player) : null;
    }

    private CompletableFuture<Void> loadStanding() {
        StaffViewer viewer = new StaffViewer(platform, viewerUuid);
        if (placements.stream().noneMatch(placement -> mayApply(viewer, placement.getType()))) {
            return CompletableFuture.completedFuture(null);
        }
        return httpClient.getPlayerStanding(targetUuid)
                .<@Nullable PlayerStandingResponse>handle((answer, failure) -> answer)
                .thenAccept(answer -> standing = answer);
    }

    private static boolean mayApply(StaffViewer viewer, PunishmentTypesResponse.PunishmentTypeData type) {
        return viewer.allows(StaffRequirements.applyPunishment(type.getOrdinal()));
    }

    private void buildPunishmentGrid() {
        StaffViewer viewer = new StaffViewer(platform, viewerUuid);

        for (PunishMenuLayout.Placement placement : placements) {
            int guiSlot = GUI_SLOTS[placement.getSlotNumber() - 1];
            if (mayApply(viewer, placement.getType()))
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
        PlayerStandingResponse known = standing;
        ChatText socialStatus = OffenseLevelText.of(locale, known == null ? null : known.getSocialStatus());
        ChatText gameplayStatus = OffenseLevelText.of(locale, known == null ? null : known.getGameplayStatus());
        Map<String, Object> values = new HashMap<>();
        values.put("social-points", known == null ? UNKNOWN_POINTS : String.valueOf(known.getSocialPoints()));
        values.put("gameplay-points", known == null ? UNKNOWN_POINTS : String.valueOf(known.getGameplayPoints()));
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
