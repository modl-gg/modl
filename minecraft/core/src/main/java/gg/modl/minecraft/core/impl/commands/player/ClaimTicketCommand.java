package gg.modl.minecraft.core.impl.commands.player;

import gg.modl.minecraft.core.command.ChatTextActor;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.ClaimTicketRequest;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.command.OwnAccountOnly;
import gg.modl.minecraft.core.command.PlayerOnly;
import gg.modl.minecraft.core.service.TicketService;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.ApiFailures;
import lombok.RequiredArgsConstructor;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class ClaimTicketCommand {
    private static final long COOLDOWN_MS = 5_000;
    private static final String COOLDOWN_KEY = "tclaim";

    private final Platform platform;
    private final HttpClientHolder httpClientHolder;
    private final LocaleManager localeManager;
    private final TicketService ticketUtil;
    private final Cache cache;

    @Command("tclaim")
    @Description("Link an unlinked ticket to your account")
    @PlayerOnly @OwnAccountOnly
    public void claimTicket(CommandActor actor, String ticketId, String accessKey) {
        AbstractPlayer player = platform.getAbstractPlayer(actor.uniqueId(), false);
        if (player == null) {
            ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
            return;
        }
        if (onCooldown(actor)) return;

        ChatTextActor.reply(actor, localeManager.text("messages.claiming_ticket", mapOf("ticketId", ticketId)));

        ClaimTicketRequest request = new ClaimTicketRequest(
            ticketId,
            player.getUuid().toString(),
            player.getUsername(),
            accessKey.trim()
        );

        httpClientHolder.getClient().claimTicket(request).thenAccept(response -> {
            if (response.isSuccess()) {
                ChatTextActor.reply(actor, localeManager.text("messages.ticket_claimed_success",
                    mapOf("ticketId", ticketId, "subject", response.getSubject() != null ? response.getSubject() : localeManager.getUnknownWord())));

                ticketUtil.sendTicketLink(actor, localeManager.getMessage("messages.view_ticket_label"), ticketId,
                        response.getPublicUrl());
            } else ChatTextActor.reply(actor, localeManager.text("messages.ticket_claim_failed",
                    mapOf("error", localeManager.sanitizeErrorMessage(response.getMessage()))));
        }).exceptionally(throwable -> {
            ChatTextActor.reply(actor, ApiFailures.describe(localeManager, "messages.ticket_claim_failed", throwable));
            return null;
        });
    }

    private boolean onCooldown(CommandActor actor) {
        CachedProfile profile = cache.getPlayerProfile(actor.uniqueId());
        if (profile == null) return false;
        if (profile.getCooldowns().tryAcquire(COOLDOWN_KEY, COOLDOWN_MS) != null) return false;

        long remaining = profile.getCooldowns().getRemainingMs(COOLDOWN_KEY, COOLDOWN_MS);
        long seconds = Math.max(1, (remaining + 999) / 1000);
        ChatTextActor.reply(actor, localeManager.text("messages.ticket_claim_cooldown",
                mapOf("seconds", String.valueOf(seconds))));
        return true;
    }
}
