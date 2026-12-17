package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.text.ChatText;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public class ChatInputManager {
    private static final long INPUT_EXPIRY_MS = 60_000;
    private static final String CANCEL_KEYWORD = "cancel";
    private static final String SKIP_KEYWORD = "skip";

    private final Platform platform;
    private final LocaleManager localeManager;
    private final LongSupplier clockMillis;
    private final Map<UUID, PendingInput> pendingInputs = new ConcurrentHashMap<>();

    public ChatInputManager(Platform platform, LocaleManager localeManager) {
        this(platform, localeManager, System::currentTimeMillis);
    }

    ChatInputManager(Platform platform, LocaleManager localeManager, LongSupplier clockMillis) {
        this.platform = platform;
        this.localeManager = localeManager;
        this.clockMillis = clockMillis;
    }

    @Getter @RequiredArgsConstructor
    private static final class PendingInput {
        private final ChatText prompt;
        private final Consumer<String> callback;
        private final @Nullable Runnable skipCallback;
        private final Runnable cancelCallback;
        private final long requestedAtMillis;

        boolean isExpiredAt(long nowMillis) {
            return nowMillis - requestedAtMillis > INPUT_EXPIRY_MS;
        }
    }

    public void requestInput(UUID playerUuid, ChatText prompt, Consumer<String> callback, Runnable cancelCallback) {
        request(playerUuid, new PendingInput(prompt, callback, null, cancelCallback, clockMillis.getAsLong()));
    }

    public void requestOptionalInput(UUID playerUuid, ChatText prompt, Consumer<@Nullable String> callback, Runnable cancelCallback) {
        request(playerUuid, new PendingInput(prompt, input -> callback.accept(input), () -> callback.accept(null), cancelCallback,
            clockMillis.getAsLong()));
    }

    private void request(UUID playerUuid, PendingInput input) {
        pendingInputs.put(playerUuid, input);
        platform.sendMessage(playerUuid, ChatText.empty());
        platform.sendMessage(playerUuid, localeManager.text("menus.chat_input.prompt", mapOf("prompt", input.getPrompt())));
        platform.sendMessage(playerUuid, input.getSkipCallback() != null
            ? localeManager.text("menus.chat_input.optional_hint", mapOf("skip", SKIP_KEYWORD, "cancel", CANCEL_KEYWORD))
            : localeManager.text("menus.chat_input.hint", mapOf("cancel", CANCEL_KEYWORD)));
        platform.sendMessage(playerUuid, ChatText.empty());
    }

    public boolean handleChat(UUID playerUuid, String message) {
        PendingInput pending = pendingInputs.remove(playerUuid);
        if (pending == null) return false;
        if (pending.isExpiredAt(clockMillis.getAsLong())) {
            expire(playerUuid, pending);
            return false;
        }

        if (message.equalsIgnoreCase(CANCEL_KEYWORD)) {
            if (pending.getCancelCallback() != null) pending.getCancelCallback().run();
            return true;
        }

        Runnable skip = pending.getSkipCallback();
        if (skip != null && message.equalsIgnoreCase(SKIP_KEYWORD)) {
            skip.run();
            return true;
        }

        pending.getCallback().accept(message);
        return true;
    }

    private void expire(UUID playerUuid, PendingInput pending) {
        platform.runOnMainThread(() -> {
            platform.sendMessage(playerUuid, localeManager.text("menus.chat_input.timed_out"));
            pending.getCancelCallback().run();
        });
    }

    public void cancelInput(UUID playerUuid) {
        PendingInput pending = pendingInputs.remove(playerUuid);
        if (pending != null && pending.getCancelCallback() != null) {
            pending.getCancelCallback().run();
        }
    }

    public void clearOnDisconnect(UUID playerUuid) {
        pendingInputs.remove(playerUuid);
    }

    public void cleanupExpired() {
        long nowMillis = clockMillis.getAsLong();
        List<Map.Entry<UUID, PendingInput>> expired = new ArrayList<>();
        pendingInputs.entrySet().removeIf(entry -> {
            if (entry.getValue().isExpiredAt(nowMillis)) {
                expired.add(new AbstractMap.SimpleImmutableEntry<>(entry.getKey(), entry.getValue()));
                return true;
            }
            return false;
        });
        for (Map.Entry<UUID, PendingInput> e : expired) {
            expire(e.getKey(), e.getValue());
        }
    }
}
