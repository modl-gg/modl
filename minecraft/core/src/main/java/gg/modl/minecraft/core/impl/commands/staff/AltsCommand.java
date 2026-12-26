package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.LinkedAccountsResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.RequiresPlayerView;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.impl.menus.inspect.AltsMenu;
import gg.modl.minecraft.core.impl.menus.util.MenuAsync;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.util.Pagination;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.command.CommandActor;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class AltsCommand {
    private static final NamedColor STATUS_COLOR_BANNED = NamedColor.RED, STATUS_COLOR_MUTED = NamedColor.YELLOW, STATUS_COLOR_CLEAN = NamedColor.GREEN;
    private static final int ENTRIES_PER_PAGE = 8;

    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;

    @Command("alts")
    @Description("Open the alts menu for a player, or use -p to print to chat")
    @StaffOnly
    @RequiresPlayerView
    public void alts(CommandActor actor, @Named("player") String playerQuery, @Optional @Nullable String flags) {
        if (flags == null) flags = "";
        int page = Pagination.parsePrintFlags(flags);
        boolean printMode = page > 0;

        if (CommandUtil.rendersAsText(actor, platform, printMode)) {
            printAlts(actor, playerQuery, Math.max(1, page));
            return;
        }

        UUID senderUuid = actor.uniqueId();
        ProfileMenuOpener.openProfileMenu(actor, httpClientHolder.getClient(), platform, cache, localeManager, playerQuery,
                (target, senderName, viewer) -> {
                    AltsMenu menu = new AltsMenu(
                        platform, httpClientHolder.getClient(), senderUuid, senderName, target, null);
                    MenuAsync.displayWhenLoaded(platform, menu.getDataFuture(), viewer, menu::display);
                });
    }

    private void printAlts(CommandActor actor, String playerQuery, int page) {
        PlayerLookupRequest request = PlayerLookupRequest.builder().query(playerQuery).build();

        httpClientHolder.getClient().lookupPlayer(request).thenCompose(response -> {
            if (!response.isSuccess() || response.getData() == null) {
                ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
                return CompletableFuture.completedFuture(null);
            }
            String playerName = response.getData().getCurrentUsername();
            return loadPage(UUID.fromString(response.getData().getMinecraftUuid()), page)
                    .thenAccept(loaded -> displayAlts(actor, playerName, loaded));
        }).exceptionally(throwable -> CommandUtil.handleException(actor, throwable, localeManager));
    }

    private CompletableFuture<LoadedPage> loadPage(UUID target, int page) {
        return requestPage(target, page).thenCompose(loaded -> {
            int total = loaded.getAnswer().getTotalCount();
            boolean pastTheEnd = loaded.getAnswer().getLinkedAccounts().isEmpty() && total > 0;
            if (!pastTheEnd) return CompletableFuture.completedFuture(loaded);
            return requestPage(target, Pagination.paginate(total, ENTRIES_PER_PAGE, page).getTotalPages());
        });
    }

    private CompletableFuture<LoadedPage> requestPage(UUID target, int page) {
        return httpClientHolder.getClient().getLinkedAccounts(target, page, ENTRIES_PER_PAGE)
                .thenApply(answer -> new LoadedPage(answer, page));
    }

    private void displayAlts(CommandActor actor, String playerName, LoadedPage loaded) {
        LinkedAccountsResponse answer = loaded.getAnswer();
        List<Account> linkedAccounts = answer.getLinkedAccounts();
        ChatTextActor.reply(actor, localeManager.text("print.alts.header", mapOf("player", playerName)));

        if (linkedAccounts.isEmpty()) ChatTextActor.reply(actor, localeManager.text("print.alts.empty"));
        else PaginatedChatPrinter.printServerPage(actor, localeManager, linkedAccounts, answer.getTotalCount(),
                ENTRIES_PER_PAGE, loaded.getPage(), answer.isTruncated() ? "print.alts.total_truncated" : "print.alts.total",
                (index, ordinal) -> replyAltEntry(actor, linkedAccounts.get(index), ordinal));

        ChatTextActor.reply(actor, localeManager.text("print.alts.footer"));
    }

    private void replyAltEntry(CommandActor actor, Account account, int ordinal) {
        Object username = localeManager.orUnknown(account.currentUsername());

        Object uuid = account.getMinecraftUuid() != null ? account.getMinecraftUuid().toString() : localeManager.unknownWord();
        boolean isBanned = account.hasActiveBan();
        boolean isMuted = account.hasActiveMute();

        ChatText status;
        if (isBanned && isMuted) status = localeManager.text("print.alts.status_banned_and_muted");
        else if (isBanned) status = localeManager.text("print.alts.status_banned");
        else if (isMuted) status = localeManager.text("print.alts.status_muted");
        else status = localeManager.text("print.alts.status_clean");

        ChatText color = ChatText.colorMark(isBanned ? STATUS_COLOR_BANNED : (isMuted ? STATUS_COLOR_MUTED : STATUS_COLOR_CLEAN));

        ChatTextActor.reply(actor, localeManager.text("print.alts.entry", mapOf(
                "ordinal", String.valueOf(ordinal),
                "color", color,
                "username", username,
                "uuid", uuid,
                "status", status
        )));
    }

    @Value
    private static class LoadedPage {
        LinkedAccountsResponse answer;
        int page;
    }
}
