package gg.modl.minecraft.core.impl.commands.player;

import gg.modl.minecraft.core.command.ChatTextActor;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.command.PlayerOnly;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteSnapshot;
import gg.modl.minecraft.core.player.PlayerName;
import lombok.RequiredArgsConstructor;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class IAmMutedCommand {
    private static final long COOLDOWN_MS = TimeUnit.MINUTES.toMillis(5);
    private static final String COOLDOWN_KEY = "iammuted";
    private static final int SECONDS_PER_MINUTE = 60;

    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;
    private final PlayerTargets targets;

    @Command("iammuted")
    @Description("Send a message to another player informing them you are muted (only usable if you are actually muted)")
    @PlayerOnly
    public void iAmMuted(CommandActor actor, @Named("player") PlayerName target) {
        CachedProfile senderProfile = cache.getPlayerProfile(actor.uniqueId());
        MuteSnapshot mutes = senderProfile != null ? senderProfile.mutes().active() : MuteSnapshot.none();
        if (mutes.isEmpty()) {
            ChatTextActor.reply(actor, localeManager.text("iammuted.not_muted"));
            return;
        }
        if (remainingMs(actor) > 0) {
            replyCooldown(actor);
            return;
        }
        targets.withVisibleOnlinePlayer(actor, target, targetPlayer -> inform(actor, mutes, targetPlayer));
    }

    private void inform(CommandActor actor, MuteSnapshot mutes, AbstractPlayer target) {
        UUID senderUuid = actor.uniqueId();
        if (target.getUuid().equals(senderUuid)) {
            ChatTextActor.reply(actor, localeManager.text("iammuted.cannot_message_self"));
            return;
        }
        AbstractPlayer sender = platform.getAbstractPlayer(senderUuid);
        if (sender == null) {
            ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
            return;
        }
        if (cache.getCooldowns().tryAcquire(senderUuid, COOLDOWN_KEY, COOLDOWN_MS) == null) {
            replyCooldown(actor);
            return;
        }

        if (mutes.in(MuteSlot.CHAT) != null) send(target, "iammuted.notification_to_target", sender);
        if (mutes.in(MuteSlot.VOICE) != null) send(target, "iammuted.voice_line", sender);
        ChatTextActor.reply(actor, localeManager.text("iammuted.success_message", mapOf("target", target.getUsername())));
    }

    private void send(AbstractPlayer target, String messageKey, AbstractPlayer sender) {
        platform.sendMessage(target.getUuid(), localeManager.text(messageKey, mapOf("sender", sender.getUsername())));
    }

    private long remainingMs(CommandActor actor) {
        return cache.getCooldowns().remainingMs(actor.uniqueId(), COOLDOWN_KEY, COOLDOWN_MS);
    }

    private void replyCooldown(CommandActor actor) {
        long remaining = remainingMs(actor);
        ChatTextActor.reply(actor, localeManager.text("iammuted.cooldown_message", mapOf(
            "minutes", String.valueOf(TimeUnit.MILLISECONDS.toMinutes(remaining)),
            "seconds", String.valueOf(TimeUnit.MILLISECONDS.toSeconds(remaining) % SECONDS_PER_MINUTE)
        )));
    }
}
