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
import gg.modl.minecraft.core.impl.menus.util.Presence;
import gg.modl.minecraft.core.impl.menus.util.ReportRenderUtil;
import gg.modl.minecraft.core.impl.menus.util.SkinTextureCache;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.NamedColor;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.function.Consumer;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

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

        Map<String, String> vars = buildAltVars(alt, locale);

        List<String> lore = new ArrayList<>();
        for (String line : locale.getMessageList("menus.alt_item.lore")) {
            String processed = line;
            for (Map.Entry<String, String> entry : vars.entrySet()) {
                processed = processed.replace("{" + entry.getKey() + "}", entry.getValue());
            }
            if (processed.contains("\n"))
                lore.addAll(Arrays.asList(processed.split("\n")));
            else
                lore.add(processed);
        }

        String title = locale.getMessage("menus.alt_item.title", vars);

        CirrusItem headItem = CirrusItem.of(
                CirrusItemType.PLAYER_HEAD,
                CirrusChatElement.ofLegacyText(title),
                MenuItems.lore(lore)
        );

        return SkinTextureCache.applyCached(headItem, alt.getMinecraftUuid());
    }

    private Map<String, String> buildAltVars(Account alt, LocaleManager locale) {
        List<Punishment> activePunishments = alt.getPunishments().stream()
                .filter(Punishment::isActive)
                .collect(Collectors.toList());
        long activeCount = activePunishments.size();
        long inactiveCount = alt.getPunishments().size() - activeCount;

        CachedProfile onlineProfile = PluginServices.cache().getPlayerProfile(alt.getMinecraftUuid());
        boolean isOnline = onlineProfile != null;
        String knownServer = knownServer(alt, isOnline);

        Map<String, String> vars = new HashMap<>();
        vars.put("color", resolveStatusColor(activePunishments));
        vars.put("player_name", getPlayerName(alt));
        vars.put("uuid", alt.getMinecraftUuid().toString());
        vars.put("is_online", (isOnline ? NamedColor.GREEN.legacy() : NamedColor.RED.legacy()) + locale.getYesNoWord(isOnline));
        vars.put("presence", Presence.describe(locale, isOnline, onlineProfile != null ? onlineProfile.getSessionDuration() : 0L,
                Presence.latestUsernameDate(alt), knownServer));
        vars.put("server", knownServer != null ? knownServer : locale.getUnknownWord());
        boolean realIpLogged = !alt.getIpList().isEmpty();
        vars.put("real_ip", (realIpLogged ? NamedColor.GREEN.legacy() : NamedColor.RED.legacy()) + locale.getYesNoWord(realIpLogged));
        vars.put("first_login", Presence.firstJoinText(locale, alt));
        vars.put("punishments", buildPunishmentsSummary(locale, activePunishments, activeCount, inactiveCount));
        return vars;
    }

    private static String resolveStatusColor(List<Punishment> activePunishments) {
        if (activePunishments.stream().anyMatch(Punishment::isBanType)) return NamedColor.RED.legacy();
        if (activePunishments.stream().anyMatch(Punishment::isMuteType)) return NamedColor.YELLOW.legacy();
        return NamedColor.GREEN.legacy();
    }

    private @Nullable String knownServer(Account alt, boolean isOnline) {
        if (isOnline) return platform.getPlayerServer(alt.getMinecraftUuid());
        Object lastServer = alt.getData().get("lastServer");
        return lastServer instanceof String ? (String) lastServer : null;
    }

    private static String buildPunishmentsSummary(LocaleManager locale, List<Punishment> activePunishments,
                                                  long activeCount, long inactiveCount) {
        StringBuilder punishmentsBuilder = new StringBuilder();
        if (activeCount > 0) {
            List<String> activeLines = locale.getMessageList("menus.alt_item.punishment_line_active_true");
            String activeFormat = locale.getMessage("menus.alt_item.active_punishment_format");
            StringBuilder activePunishmentList = new StringBuilder();
            for (int i = 0; i < activePunishments.size(); i++) {
                Punishment p = activePunishments.get(i);
                String pRemaining = locale.getMessage("general.permanent");
                Instant effectiveExpiry = p.getEffectiveExpiry();
                if (effectiveExpiry != null) {
                    long remaining = effectiveExpiry.toEpochMilli() - System.currentTimeMillis();
                    pRemaining = MenuItems.formatDuration(remaining > 0 ? remaining : 0);
                }
                String formattedPunishment = activeFormat
                        .replace("{punishment_id}", p.getId())
                        .replace("{punishment_date}", MenuItems.formatDate(p.getIssued()))
                        .replace("{punishment_type}", p.getTypeCategory())
                        .replace("{punishment_remaining}", pRemaining);
                if (i > 0)
                    activePunishmentList.append("\n");
                activePunishmentList.append(formattedPunishment);
            }

            for (int i = 0; i < activeLines.size(); i++) {
                String line = activeLines.get(i)
                        .replace("{active_count}", String.valueOf(activeCount))
                        .replace("{active_punishment_list}", activePunishmentList.toString());
                if (i > 0)
                    punishmentsBuilder.append("\n");
                punishmentsBuilder.append(line);
            }
        } else {
            List<String> inactiveLines = locale.getMessageList("menus.alt_item.punishment_line_active_false");
            for (int i = 0; i < inactiveLines.size(); i++) {
                String line = inactiveLines.get(i)
                        .replace("{inactive_count}", String.valueOf(inactiveCount));
                if (i > 0)
                    punishmentsBuilder.append("\n");
                punishmentsBuilder.append(line);
            }
        }
        return punishmentsBuilder.toString();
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
