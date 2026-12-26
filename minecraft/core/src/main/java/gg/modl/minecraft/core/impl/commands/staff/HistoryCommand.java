package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.RequiresPlayerView;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.impl.menus.inspect.HistoryMenu;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.impl.menus.util.MenuItems;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Placeholders;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.util.NewestFirst;
import gg.modl.minecraft.core.util.Pagination;
import gg.modl.minecraft.core.punishment.PunishmentTypeCacheManager;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.command.CommandActor;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class HistoryCommand {
    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final PunishmentTypeCacheManager punishmentTypeCache;

    @Command("history")
    @Description("Open the punishment history menu for a player, or use -p to print to chat")
    @StaffOnly
    @RequiresPlayerView
    public void history(CommandActor actor, @Named("player") String playerQuery, @Optional @Nullable String flags) {
        if (flags == null) flags = "";
        int page = Pagination.parsePrintFlags(flags);
        boolean printMode = page > 0;

        if (CommandUtil.rendersAsText(actor, platform, printMode)) {
            printHistory(actor, playerQuery, Math.max(1, page));
            return;
        }

        UUID senderUuid = actor.uniqueId();
        ProfileMenuOpener.openProfileMenu(actor, httpClientHolder.getClient(), platform, cache, localeManager, playerQuery,
                (target, senderName, viewer) -> {
                    HistoryMenu menu = new HistoryMenu(
                        platform, httpClientHolder.getClient(), senderUuid, senderName, target, null);
                    MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), viewer, menu::display);
                });
    }

    private void printHistory(CommandActor actor, String playerQuery, int page) {

        StaffProfileLookup.lookupPlayerProfile(httpClientHolder.getClient(), platform, playerQuery).thenAccept(profileResponse -> {
            if (profileResponse.getStatus() == 200) {
                Account profile = profileResponse.getProfile();
                displayHistory(actor, profile.currentUsernameOr(playerQuery), profile, page);
            } else ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
        }).exceptionally(throwable -> {
            CommandUtil.handleException(actor, throwable, localeManager);
            return null;
        });
    }

    private static final int ENTRIES_PER_PAGE = 8;

    private void displayHistory(CommandActor actor, String playerName, Account profile, int page) {
        List<Punishment> punishments = NewestFirst.of(profile.getPunishments(), Punishment::getIssued);
        ChatTextActor.reply(actor, localeManager.text("print.history.header", mapOf("player", playerName)));

        if (punishments.isEmpty()) ChatTextActor.reply(actor, localeManager.text("print.history.empty"));
        else PaginatedChatPrinter.printPageWithTotal(actor, localeManager, punishments, ENTRIES_PER_PAGE, page,
                "print.history.total", (index, ordinal) -> replyHistoryEntry(actor, punishments.get(index), ordinal));

        ChatTextActor.reply(actor, localeManager.text("print.history.footer"));
    }

    private void replyHistoryEntry(CommandActor actor, Punishment punishment, int ordinal) {
        ChatText type = punishmentTypeCache.getNameByOrdinal(punishment.getTypeOrdinal(), localeManager);
        boolean isKick = punishment.isKickType();

        Long effectiveDuration = punishment.getEffectiveDuration();
        Object duration;
        if (isKick) duration = "";
        else if (effectiveDuration == null || effectiveDuration <= 0) duration = localeManager.permanentDurationWord();
        else duration = MenuItems.formatDuration(effectiveDuration);

        Map<String, Object> vars = new HashMap<>();
        vars.put("ordinal", String.valueOf(ordinal));
        vars.put("type", type);
        vars.put("id", punishment.getId());
        vars.put("issuer", punishment.getIssuerName());
        vars.put("date", localeManager.formatDate(punishment.getIssued()));
        vars.put("duration", duration);

        String entryKey = isKick ? "print.history.entry_kick" : stateEntryKey(punishment, effectiveDuration, vars);
        ChatTextActor.reply(actor, localeManager.text(entryKey, Placeholders.merged(vars, mapOf("reason", localeManager.renderedReason(punishment.getIssuedReason())))));
    }

    private String stateEntryKey(Punishment punishment, @Nullable Long effectiveDuration, Map<String, Object> vars) {
        Instant pardonDate = punishment.getPardonDate();
        Instant rollbackDate = punishment.getRollbackDate();
        if (pardonDate != null) {
            vars.put("pardoned_ago", MenuItems.formatTimeSince(pardonDate));
            return "print.history.entry_pardoned";
        }
        if (rollbackDate != null) {
            vars.put("rolled_back_ago", MenuItems.formatTimeSince(rollbackDate));
            return "print.history.entry_rolled_back";
        }
        if (punishment.getStarted() == null) return "print.history.entry_unstarted";
        Instant effectiveExpiry = punishment.getEffectiveExpiry();
        if (punishment.isActive()) {
            if (effectiveDuration == null || effectiveDuration <= 0) return "print.history.entry_permanent";
            long remaining = effectiveExpiry != null
                    ? effectiveExpiry.toEpochMilli() - System.currentTimeMillis() : 0;
            vars.put("expiry", MenuItems.formatDuration(remaining > 0 ? remaining : 0));
            return "print.history.entry_active";
        }
        if (effectiveExpiry != null) {
            long expiredAgo = System.currentTimeMillis() - effectiveExpiry.toEpochMilli();
            vars.put("expired_ago", MenuItems.formatDuration(expiredAgo > 0 ? expiredAgo : 0));
        } else vars.put("expired_ago", localeManager.unknownWord());
        return "print.history.entry_expired";
    }

}

