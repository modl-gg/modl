package gg.modl.minecraft.core.service;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.TextClick;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfile.CooldownReservation;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.CommandUtil;
import gg.modl.minecraft.core.util.ApiFailures;
import lombok.RequiredArgsConstructor;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class TicketService {
    private static final long COOLDOWN_MS = 60_000;

    private final Cache cache;
    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final LocaleManager localeManager;

    public boolean checkCooldown(CommandActor actor, TicketKind kind) {
        CachedProfile profile = cache.getPlayerProfile(actor.uniqueId());
        if (profile == null) return false;

        String cooldownKey = cooldownKey(kind);
        if (!profile.getCooldowns().isOnCooldown(cooldownKey, COOLDOWN_MS)) return false;

        replyCooldown(text -> ChatTextActor.reply(actor, text), profile, cooldownKey);
        return true;
    }

    public @Nullable CooldownReservation reserve(CommandActor actor, TicketKind kind) {
        return reserve(actor.uniqueId(), text -> ChatTextActor.reply(actor, text), kind);
    }

    public @Nullable CooldownReservation reserve(UUID playerUuid, Consumer<ChatText> reply, TicketKind kind) {
        CachedProfile profile = cache.getPlayerProfile(playerUuid);
        if (profile == null) return CooldownReservation.untracked();

        String cooldownKey = cooldownKey(kind);
        CooldownReservation reservation = profile.getCooldowns().tryAcquire(cooldownKey, COOLDOWN_MS);
        if (reservation == null) replyCooldown(reply, profile, cooldownKey);
        return reservation;
    }

    private void replyCooldown(Consumer<ChatText> reply, CachedProfile profile, String cooldownKey) {
        long remainingMs = profile.getCooldowns().getRemainingMs(cooldownKey, COOLDOWN_MS);
        long remainingSeconds = Math.max(1, (remainingMs + 999) / 1000);
        reply.accept(localeManager.text("messages.ticket_cooldown",
                mapOf("seconds", String.valueOf(remainingSeconds))));
    }

    private static String cooldownKey(TicketKind kind) {
        return "ticket:" + kind.name();
    }

    public void submitPlayerFormTicket(CommandActor actor, String ticketType, TicketKind kind, @Nullable String titlePrefix) {
        AbstractPlayer player = platform.getAbstractPlayer(actor.uniqueId(), false);
        if (player == null) {
            ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
            return;
        }
        CooldownReservation reservation = reserve(actor, kind);
        if (reservation == null) return;

        String createdServer = platform.getPlayerServer(actor.uniqueId());
        String title = titlePrefix == null ? null : titlePrefix + player.getUsername();

        CreateTicketRequest request = CreateTicketRequest.builder()
            .creatorUuid(player.getUuid().toString())
            .type(ticketType)
            .creatorName(player.getUsername())
            .subject(title)
            .priority("normal")
            .createdServer(createdServer)
            .tags(listOf())
            .build();

        submitTicket(actor, kind, reservation, () -> httpClientHolder.getClient().createUnfinishedTicket(request), false);
    }

    public void submitFinishedTicket(CommandActor actor, CreateTicketRequest request, TicketKind kind,
                                     CooldownReservation reservation) {
        submitTicket(actor, kind, reservation, () -> httpClientHolder.getClient().createTicket(request), true);
    }

    public boolean denySelfReport(CommandActor actor, AbstractPlayer reporter, AbstractPlayer targetPlayer) {
        if (reporter == null || targetPlayer == null) return false;
        if (!reporter.getUuid().equals(targetPlayer.getUuid())) return false;

        ChatTextActor.reply(actor, localeManager.text("messages.cannot_report_self"));
        return true;
    }

    private void submitTicket(CommandActor actor, TicketKind kind, CooldownReservation reservation,
                              Supplier<CompletableFuture<CreateTicketResponse>> submitter, boolean finished) {
        String startKey = finished ? "messages.submitting" : "messages.creating";
        ChatTextActor.reply(actor, localeManager.text(startKey, mapOf("type", kind.inlineName(localeManager))));

        CompletableFuture<CreateTicketResponse> future;
        try {
            future = submitter.get();
        } catch (RuntimeException failure) {
            reservation.release();
            throw failure;
        }
        future.thenAccept(response -> {
            String ticketId = response.getTicketId();
            if (response.isSuccess() && ticketId != null) {
                handleTicketSuccess(actor, ticketId, response.getPublicUrl(), kind, finished);
            } else {
                reservation.release();
                handleTicketFailure(actor, kind, response.getMessage(), finished);
            }
        }).exceptionally(throwable -> {
            reservation.release();
            if (throwable.getCause() instanceof PanelUnavailableException) {
                ChatTextActor.reply(actor, ApiFailures.unavailable(localeManager, (PanelUnavailableException) throwable.getCause()));
            } else {
                handleTicketFailure(actor, kind, throwable.getMessage(), finished);
            }
            return null;
        });
    }

    private void handleTicketSuccess(CommandActor actor, String ticketId, @Nullable String publicUrl, TicketKind kind,
                                     boolean finished) {
        String successKey = finished ? "messages.success" : "messages.created";
        ChatTextActor.reply(actor, localeManager.text(successKey, mapOf("type", kind.displayName(localeManager))));
        ChatTextActor.reply(actor, localeManager.text("messages.ticket_id", mapOf("ticketId", ticketId)));

        String label = finished
                ? localeManager.getMessage("messages.view_ticket_label")
                : localeManager.getMessage("messages.complete_form_label", mapOf("type", kind.inlineName(localeManager)));
        sendTicketLink(actor, label, ticketId, publicUrl);
    }

    private void handleTicketFailure(CommandActor actor, TicketKind kind, @Nullable String errorMessage, boolean finished) {
        String failureKey = finished ? "messages.failed_submit" : "messages.failed_create";
        ChatTextActor.reply(actor, localeManager.text(failureKey,
                mapOf("type", kind.inlineName(localeManager), "error", localeManager.sanitizeErrorMessage(errorMessage))));
        ChatTextActor.reply(actor, localeManager.text("messages.try_again"));
    }

    public void sendTicketLink(CommandActor actor, String label, String ticketId, @Nullable String publicUrl) {
        if (publicUrl == null || publicUrl.isEmpty()) return;
        if (CommandUtil.isConsole(actor)) {
            ChatTextActor.reply(actor, localeManager.text("messages.console_ticket_url", mapOf("message", label, "url", publicUrl)));
            return;
        }
        sendTicketLink(actor.uniqueId(), label, ticketId, publicUrl);
    }

    public void sendTicketLink(UUID playerUuid, String label, String ticketId, @Nullable String publicUrl) {
        if (publicUrl == null || publicUrl.isEmpty()) return;
        ChatText message = ChatText.fromLegacy(label + ": ").colored(NamedColor.GRAY)
                .append(localeManager.text("messages.click_to_view")
                        .colored(NamedColor.AQUA)
                        .decorated(Decoration.UNDERLINED)
                        .onClick(TextClick.openUrl(publicUrl))
                        .withHover(localeManager.text("messages.click_to_view_hover", mapOf("ticketId", ticketId))));
        platform.runOnMainThread(() -> platform.sendMessage(playerUuid, message));
    }
}
