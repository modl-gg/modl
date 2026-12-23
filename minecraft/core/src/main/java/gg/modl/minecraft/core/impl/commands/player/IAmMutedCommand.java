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
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteSnapshot;
import gg.modl.minecraft.core.player.PlayerName;
import lombok.RequiredArgsConstructor;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class IAmMutedCommand {
    private static final long COOLDOWN_DURATION = TimeUnit.MINUTES.toMillis(5);
    private static final String COOLDOWN_KEY = "iammuted";
    private static final int SECONDS_PER_MINUTE = 60;

    private final Platform platform;
    private final Cache cache;
    private final LocaleManager localeManager;

    @Command("iammuted")
    @Description("Send a message to another player informing them you are muted (only usable if you are actually muted)")
    @PlayerOnly
    public void iAmMuted(CommandActor actor, @Named("player") PlayerName target) {
        UUID senderUuid = actor.uniqueId();

        CachedProfile senderProfile = cache.getPlayerProfile(senderUuid);
        MuteSnapshot mutes = senderProfile != null ? senderProfile.mutes().active() : MuteSnapshot.none();
        if (senderProfile == null || mutes.isEmpty()) {
            ChatTextActor.reply(actor, localeManager.text("iammuted.not_muted"));
            return;
        }
        if (!checkAndNotifyCooldown(actor, senderProfile)) return;
        AbstractPlayer targetPlayer = platform.getAbstractPlayer(target.value());
        if (targetPlayer == null || !targetPlayer.isOnline()) {
            ChatTextActor.reply(actor, localeManager.text("messages.player_not_online"));
            return;
        }
        if (targetPlayer.getUuid().equals(senderUuid)) {
            ChatTextActor.reply(actor, localeManager.text("iammuted.cannot_message_self"));
            return;
        }

        AbstractPlayer senderPlayer = platform.getAbstractPlayer(senderUuid);
        if (senderPlayer == null) {
            ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
            return;
        }
        if (mutes.in(MuteSlot.CHAT) != null) {
            platform.sendMessage(targetPlayer.getUuid(), localeManager.text("iammuted.notification_to_target", mapOf(
                "sender", senderPlayer.getUsername()
            )));
        }
        if (mutes.in(MuteSlot.VOICE) != null) {
            platform.sendMessage(targetPlayer.getUuid(), localeManager.text("iammuted.voice_line", mapOf(
                "sender", senderPlayer.getUsername()
            )));
        }
        ChatTextActor.reply(actor, localeManager.text("iammuted.success_message", mapOf(
            "target", targetPlayer.getUsername()
        )));

        senderProfile.getCooldowns().set(COOLDOWN_KEY);
    }

    private boolean checkAndNotifyCooldown(CommandActor actor, CachedProfile profile) {
        if (!profile.getCooldowns().isOnCooldown(COOLDOWN_KEY, COOLDOWN_DURATION)) return true;

        long remaining = profile.getCooldowns().getRemainingMs(COOLDOWN_KEY, COOLDOWN_DURATION);
        long remainingMinutes = TimeUnit.MILLISECONDS.toMinutes(remaining);
        long remainingSeconds = TimeUnit.MILLISECONDS.toSeconds(remaining) % SECONDS_PER_MINUTE;
        ChatTextActor.reply(actor, localeManager.text("iammuted.cooldown_message", mapOf(
            "minutes", String.valueOf(remainingMinutes),
            "seconds", String.valueOf(remainingSeconds)
        )));
        return false;
    }
}
