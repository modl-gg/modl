package gg.modl.minecraft.core.player;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.PlayerNames;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.request.PlayerNameRequest;
import gg.modl.minecraft.api.http.response.PlayerNameResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.integration.mojang.WebPlayer;
import gg.modl.minecraft.core.util.Throwables;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;

import static gg.modl.minecraft.core.util.Java8Collections.failedFuture;

public final class PlayerLookupService {
    private final Platform platform;
    private final HttpClientHolder httpClientHolder;
    private final Executor mojangLookups;
    private final Function<String, WebPlayer> mojangNames;
    private final boolean queryMojang;

    public PlayerLookupService(Platform platform, HttpClientHolder httpClientHolder, Executor mojangLookups,
                               Function<String, WebPlayer> mojangNames, boolean queryMojang) {
        this.platform = platform;
        this.httpClientHolder = httpClientHolder;
        this.mojangLookups = mojangLookups;
        this.mojangNames = mojangNames;
        this.queryMojang = queryMojang;
    }

    public CompletableFuture<Optional<AbstractPlayer>> lookupPlayer(String target) {
        if (!PlayerNames.isValid(target)) return CompletableFuture.completedFuture(Optional.empty());
        AbstractPlayer online = platform.getAbstractPlayer(target);
        if (online != null) return CompletableFuture.completedFuture(Optional.of(online));

        return requestAccount(target).handle(Answer::new).thenCompose(answer -> playerFrom(answer, target));
    }

    private CompletableFuture<Optional<AbstractPlayer>> playerFrom(Answer answer, String target) {
        if (answer.unanswered() && queryMojang) return lookupMojang(target);
        Optional<AbstractPlayer> player = answer.account().map(account -> toPlayer(account, target));
        return CompletableFuture.completedFuture(player);
    }

    public CompletableFuture<Optional<Account>> lookupAccount(String target) {
        if (!PlayerNames.isValid(target)) return CompletableFuture.completedFuture(Optional.empty());
        return requestAccount(target).handle((response, failure) -> new Answer(response, failure).account());
    }

    private CompletableFuture<PlayerNameResponse> requestAccount(String target) {
        try {
            return httpClientHolder.getClient().getPlayer(new PlayerNameRequest(target, queryMojang));
        } catch (RuntimeException notConnected) {
            return failedFuture(notConnected);
        }
    }

    private CompletableFuture<Optional<AbstractPlayer>> lookupMojang(String target) {
        try {
            return CompletableFuture.supplyAsync(() -> toPlayer(mojangNames.apply(target)), mojangLookups);
        } catch (RejectedExecutionException saturated) {
            return failedFuture(saturated);
        }
    }

    private static Optional<AbstractPlayer> toPlayer(WebPlayer webPlayer) {
        UUID uuid = webPlayer.getUuid();
        String name = webPlayer.getName();
        if (!webPlayer.isValid() || uuid == null || name == null) return Optional.empty();
        return Optional.of(new AbstractPlayer(uuid, name, false));
    }

    private static AbstractPlayer toPlayer(Account account, String target) {
        return new AbstractPlayer(account.getMinecraftUuid(), account.currentUsernameOr(target), false);
    }

    private static final class Answer {
        private final @Nullable PlayerNameResponse response;
        private final @Nullable Throwable failure;

        private Answer(@Nullable PlayerNameResponse response, @Nullable Throwable failure) {
            this.response = response;
            this.failure = failure == null ? null : Throwables.rootCause(failure);
        }

        boolean unanswered() {
            return failure != null && !(failure instanceof ApiClientException);
        }

        Optional<Account> account() {
            if (failure == null) {
                return response != null && response.isSuccess() ? Optional.ofNullable(response.getPlayer()) : Optional.empty();
            }
            if (failure instanceof ApiClientException && ((ApiClientException) failure).isNotFound()) return Optional.empty();
            throw new CompletionException(failure);
        }
    }
}
