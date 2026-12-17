package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.core.PluginServices;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.impl.menus.base.PaginatedInspectListMenu;
import gg.modl.minecraft.core.impl.menus.pagination.PaginatedDataSource.FetchResult;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.InspectTabItems.InspectTab;
import gg.modl.minecraft.core.impl.menus.util.InspectProfiles;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.impl.menus.util.PlayerHeadItemBuilder;
import gg.modl.minecraft.core.impl.menus.util.Presence;
import gg.modl.minecraft.core.impl.menus.util.ReportRenderUtil;
import gg.modl.minecraft.core.impl.menus.util.SkinTextureCache;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.function.Consumer;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class AltsMenu extends PaginatedInspectListMenu<Account> {
    private static final int PAGE_SIZE = 7;
    private static final int INITIAL_LOAD_PAGES = 2;

    @Getter private final CompletableFuture<Void> dataFuture;

    public AltsMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                    InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction) {
        super(ReportRenderUtil.playerTitle("menus.titles.alts", target.account()), platform, httpClient, viewerUuid, viewerName, target, backAction, InspectTab.ALTS, PAGE_SIZE);

        this.dataFuture = loadLinkedAccounts();
    }

    private AltsMenu(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                     InspectContext target, @Nullable Consumer<CirrusPlayerWrapper> backAction,
                     List<Account> preloaded, int totalCount) {
        super(ReportRenderUtil.playerTitle("menus.titles.alts", target.account()), platform, httpClient, viewerUuid, viewerName, target, backAction, InspectTab.ALTS, PAGE_SIZE);

        dataSource.initialize(preloaded, totalCount);
        this.dataFuture = CompletableFuture.completedFuture(null);
    }

    @Override
    protected CompletableFuture<FetchResult<Account>> fetchPage(int page, int limit) {
        return httpClient.getLinkedAccounts(targetUuid, page, limit).thenApply(response -> {
            if (response.getStatus() != 200) {
                throw new IllegalStateException("The linked accounts page answered " + response.getStatus());
            }
            cacheSkinTextures(response.getLinkedAccounts());
            return new FetchResult<>(response.getLinkedAccounts(), response.getTotalCount());
        });
    }

    private CompletableFuture<Void> loadLinkedAccounts() {
        return httpClient.getLinkedAccounts(targetUuid, 1, PAGE_SIZE * INITIAL_LOAD_PAGES).thenAccept(response -> {
            if (response.getStatus() == 200) {
                List<Account> initialAccounts = new ArrayList<>(response.getLinkedAccounts());
                cacheSkinTextures(initialAccounts);
                dataSource.initialize(initialAccounts, response.getTotalCount());
            }
        });
    }

    private void cacheSkinTextures(List<Account> accounts) {
        for (Account alt : accounts) {
            SkinTextureCache.ensureCached(alt.getMinecraftUuid());
        }
    }

    @Override
    protected void openLoadedPage(Click click, int nextPage) {
        AltsMenu newMenu = new AltsMenu(platform, httpClient, viewerUuid, viewerName, target, backAction,
                dataSource.getAllLoadedItems(), dataSource.getTotalCount());
        newMenu.setInitialPage(nextPage);
        MenuAsync.displayWhenLoaded(platform, newMenu.getDataFuture(), click.player(), newMenu::display);
    }

    @Override
    protected CirrusItem emptyPlaceholder() {
        return createEmptyPlaceholder(PluginServices.locale().getMessage("menus.empty.alts"));
    }

    @Override
    protected CirrusItem mapItem(Account alt) {
        LocaleManager locale = PluginServices.locale();

        Map<String, Object> vars = buildAltVars(alt, locale);

        List<String> lore = MenuItems.renderLore(locale.getMessageList("menus.alt_item.lore"), vars);

        String title = locale.getMessage("menus.alt_item.title", vars);

        CirrusItem headItem = CirrusItem.of(
                CirrusItemType.PLAYER_HEAD,
                CirrusChatElement.ofLegacyText(title),
                MenuItems.lore(lore)
        );

        return SkinTextureCache.applyCached(headItem, alt.getMinecraftUuid());
    }

    private Map<String, Object> buildAltVars(Account alt, LocaleManager locale) {
        List<Punishment> activePunishments = alt.getPunishments().stream()
                .filter(Punishment::isActive)
                .collect(Collectors.toList());
        long activeCount = activePunishments.size();
        long inactiveCount = alt.getPunishments().size() - activeCount;

        CachedProfile onlineProfile = PluginServices.cache().getPlayerProfile(alt.getMinecraftUuid());
        boolean isOnline = onlineProfile != null;
        String knownServer = knownServer(alt, isOnline);

        Map<String, Object> vars = new HashMap<>();
        vars.put("color", ChatText.colorMark(resolveStatusColor(activePunishments)));
        vars.put("player_name", getPlayerName(alt));
        vars.put("uuid", alt.getMinecraftUuid().toString());
        vars.put("is_online", PlayerHeadItemBuilder.answer(locale, isOnline, isOnline));
        vars.put("presence", Presence.describe(locale, isOnline, onlineProfile != null ? onlineProfile.getSessionDuration() : 0L,
                Presence.latestUsernameDate(alt), knownServer));
        vars.put("server", knownServer != null ? knownServer : locale.text("general.unknown"));
        boolean realIpLogged = !alt.getIpList().isEmpty();
        vars.put("real_ip", PlayerHeadItemBuilder.answer(locale, realIpLogged, realIpLogged));
        vars.put("first_login", Presence.firstJoinText(locale, alt));
        vars.put("punishments", buildPunishmentsSummary(locale, activePunishments, activeCount, inactiveCount));
        return vars;
    }

    private static NamedColor resolveStatusColor(List<Punishment> activePunishments) {
        if (activePunishments.stream().anyMatch(Punishment::isBanType)) return NamedColor.RED;
        if (activePunishments.stream().anyMatch(Punishment::isMuteType)) return NamedColor.YELLOW;
        return NamedColor.GREEN;
    }

    private @Nullable String knownServer(Account alt, boolean isOnline) {
        if (isOnline) return platform.getPlayerServer(alt.getMinecraftUuid());
        Object lastServer = alt.getData().get("lastServer");
        return lastServer instanceof String ? (String) lastServer : null;
    }

    private static ChatText buildPunishmentsSummary(LocaleManager locale, List<Punishment> activePunishments,
                                                    long activeCount, long inactiveCount) {
        if (activeCount == 0) {
            return joinedLines(locale.textLines("menus.alt_item.punishment_line_active_false",
                    mapOf("inactive_count", String.valueOf(inactiveCount))));
        }
        List<ChatText> activeList = new ArrayList<>();
        for (Punishment p : activePunishments) {
            Instant effectiveExpiry = p.getEffectiveExpiry();
            Object remaining = effectiveExpiry == null
                    ? locale.text("general.permanent")
                    : MenuItems.formatDuration(Math.max(0, effectiveExpiry.toEpochMilli() - System.currentTimeMillis()));
            activeList.add(locale.text("menus.alt_item.active_punishment_format", mapOf(
                    "punishment_id", p.getId(),
                    "punishment_date", MenuItems.formatDate(p.getIssued()),
                    "punishment_type", p.getTypeCategory(),
                    "punishment_remaining", remaining)));
        }
        return joinedLines(locale.textLines("menus.alt_item.punishment_line_active_true", mapOf(
                "active_count", String.valueOf(activeCount),
                "active_punishment_list", joinedLines(activeList))));
    }

    private static ChatText joinedLines(List<ChatText> lines) {
        ChatText joined = ChatText.empty();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) joined = joined.append(ChatText.literal("\n"));
            joined = joined.append(lines.get(i));
        }
        return joined;
    }

    @Override
    protected void handleItemClick(Click click, Account alt) {
        Consumer<CirrusPlayerWrapper> backToAlts = player -> {
            AltsMenu m = new AltsMenu(platform, httpClient, viewerUuid, viewerName, target, backAction);
            MenuAsync.displayWhenLoaded(platform, m.getDataFuture(), player, m::display);
        };

        CirrusPlayerWrapper viewer = click.player();
        InspectProfiles.load(platform, httpClient, viewerUuid, alt.getMinecraftUuid(), altTarget ->
                new InspectMenu(platform, httpClient, viewerUuid, viewerName, altTarget, backToAlts).display(viewer));
    }
}
