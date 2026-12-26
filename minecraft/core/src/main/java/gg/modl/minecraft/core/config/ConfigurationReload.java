package gg.modl.minecraft.core.config;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.Throwables;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.failedFuture;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class ConfigurationReload {
    private final Executor executor;
    private final LocaleManager localeManager;
    private final Runnable punishmentTypeRefresh;
    private final Runnable runtimeConfigurationReload;

    public ConfigurationReload(Executor executor, LocaleManager localeManager, Runnable punishmentTypeRefresh,
                               Runnable runtimeConfigurationReload) {
        this.executor = executor;
        this.localeManager = localeManager;
        this.punishmentTypeRefresh = punishmentTypeRefresh;
        this.runtimeConfigurationReload = runtimeConfigurationReload;
    }

    public CompletableFuture<Void> reload(Consumer<ChatText> reply) {
        reply.accept(localeManager.text("general.reloading"));
        return start().handle((ignored, failure) -> {
            reply.accept(outcome(failure));
            return null;
        });
    }

    private CompletableFuture<Void> start() {
        try {
            return CompletableFuture.runAsync(this::reloadNow, executor);
        } catch (RejectedExecutionException busy) {
            return failedFuture(busy);
        }
    }

    private void reloadNow() {
        runtimeConfigurationReload.run();
        localeManager.reloadLocale();
        punishmentTypeRefresh.run();
    }

    private ChatText outcome(@Nullable Throwable failure) {
        if (failure == null) return localeManager.text("general.reload_success");
        Throwable cause = Throwables.rootCause(failure);
        if (cause instanceof RejectedExecutionException) return localeManager.text("menus.common.action_failed");
        return localeManager.text("general.reload_error",
                mapOf("error", localeManager.sanitizeErrorMessage(cause.getMessage())));
    }
}
