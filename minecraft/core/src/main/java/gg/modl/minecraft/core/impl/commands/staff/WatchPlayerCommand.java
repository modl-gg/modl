package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.ConsumeRemaining;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.command.RequiresPermission;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.ApiFailures;
import gg.modl.minecraft.core.util.Permissions;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.command.CommandActor;

import java.util.concurrent.TimeUnit;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
@Command(WatchPlayerCommand.ALIAS_KEY)
public class WatchPlayerCommand {
    public static final String ALIAS_KEY = "watchplayer";
    public static final int MIN_HOURS = 1, MAX_HOURS = 72, MAX_REASON_LENGTH = 200;

    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final LocaleManager localeManager;
    private final PlayerTargets targets;
    private final String commandName;

    @StaffOnly
    @RequiresPermission(Permissions.VOICE_WATCH)
    public void watch(CommandActor actor, AuthorizedStaff issuer, @Named("target") PlayerName target, @Named("hours") int hours,
                      @Optional @ConsumeRemaining @Nullable String reason) {
        String trimmed = reason == null ? "" : reason.trim();
        if (hours < MIN_HOURS || hours > MAX_HOURS || trimmed.isEmpty() || !withinReasonLimit(trimmed)) {
            ChatTextActor.reply(actor, localeManager.text("watch.usage",
                    mapOf("command", commandName, "min", String.valueOf(MIN_HOURS), "max", String.valueOf(MAX_HOURS))));
            return;
        }
        targets.withAccount(actor, target, account -> addWatch(actor, issuer, account, hours, trimmed));
    }

    static boolean withinReasonLimit(String reason) {
        return reason.codePointCount(0, reason.length()) <= MAX_REASON_LENGTH;
    }

    static ChatText addedMessage(LocaleManager localeManager, String player, int hours) {
        return localeManager.text("watch.added",
                mapOf("player", player, "duration", localeManager.formatDuration(TimeUnit.HOURS.toMillis(hours))));
    }

    private void addWatch(CommandActor actor, AuthorizedStaff issuer, Account account, int hours, String reason) {
        String name = account.currentUsernameOr(account.getMinecraftUuid().toString());
        httpClientHolder.getClient().watchPlayer(account.getMinecraftUuid().toString(), hours, reason, issuer.actionIssuer())
                .thenAccept(ignored -> platform.runOnMainThread(() -> ChatTextActor.reply(actor, addedMessage(localeManager, name, hours))))
                .exceptionally(failure -> {
                    platform.runOnMainThread(() -> ChatTextActor.reply(actor, ApiFailures.describe(localeManager, "watch.error", failure)));
                    return null;
                });
    }
}
