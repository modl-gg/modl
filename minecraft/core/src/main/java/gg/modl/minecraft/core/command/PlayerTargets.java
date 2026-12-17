package gg.modl.minecraft.core.command;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.player.PlayerLookupService;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.util.ApiFailures;
import gg.modl.minecraft.core.util.CommandUtil;
import lombok.RequiredArgsConstructor;
import revxrsal.commands.command.CommandActor;

import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

@RequiredArgsConstructor
public final class PlayerTargets {
    private final PlayerLookupService lookup;
    private final Platform platform;
    private final LocaleManager localeManager;

    public void withOnlinePlayer(CommandActor actor, PlayerName name, Consumer<AbstractPlayer> action) {
        AbstractPlayer player = platform.getAbstractPlayer(name.value(), false);
        if (player != null && player.isOnline()) action.accept(player);
        else ChatTextActor.reply(actor, localeManager.text(ApiFailures.PLAYER_NOT_ONLINE_KEY));
    }

    public void withPlayer(CommandActor actor, PlayerName name, Consumer<AbstractPlayer> action) {
        settleOnMainThread(actor, lookup.lookupPlayer(name.value()), action);
    }

    public void withAccount(CommandActor actor, PlayerName name, Consumer<Account> action) {
        settleOnMainThread(actor, lookup.lookupAccount(name.value()), action);
    }

    private <T> void settleOnMainThread(CommandActor actor, CompletableFuture<Optional<T>> found, Consumer<T> action) {
        if (found.isDone()) {
            settle(actor, found, action);
            return;
        }
        found.whenComplete((result, failure) -> platform.runOnMainThread(() -> settle(actor, found, action)))
                .exceptionally(settledOnMainThread -> null);
    }

    private <T> void settle(CommandActor actor, CompletableFuture<Optional<T>> found, Consumer<T> action) {
        Optional<T> target;
        try {
            target = found.join();
        } catch (CompletionException | CancellationException failure) {
            CommandUtil.handleException(actor, failure, localeManager);
            return;
        }
        if (target.isPresent()) action.accept(target.get());
        else ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
    }
}
