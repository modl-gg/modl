package gg.modl.minecraft.core.ticket;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.CooldownReservation;
import gg.modl.minecraft.core.cache.PlayerCooldowns;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.command.CommandUtil;
import gg.modl.minecraft.core.evidence.EvidenceCapture;
import gg.modl.minecraft.core.evidence.ReportVoice;
import gg.modl.minecraft.core.http.ApiFailures;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.Decoration;
import gg.modl.minecraft.core.text.NamedColor;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.Throwables;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static gg.modl.minecraft.core.util.Java8Collections.failedFuture;
import static gg.modl.minecraft.core.util.Java8Collections.listOf;
import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class TicketService {
    private static final long COOLDOWN_MS = 60_000;
    private static final String LOOKUP_COOLDOWN_KEY = "ticket:lookup";
    private static final long LOOKUP_COOLDOWN_MS = 3_000;

    private final PlayerCooldowns cooldowns;
    private final HttpClientHolder httpClientHolder;
    private final Platform platform;
    private final LocaleManager localeManager;

    public boolean checkCooldown(CommandActor actor, TicketKind kind) {
        if (remainingMs(actor.uniqueId(), kind) == 0) return false;
        replyCooldown(actor.uniqueId(), text -> ChatTextActor.reply(actor, text), kind);
        return true;
    }

    public boolean lookupsTooFast(CommandActor actor) {
        UUID player = actor.uniqueId();
        if (cooldowns.tryAcquire(player, LOOKUP_COOLDOWN_KEY, LOOKUP_COOLDOWN_MS) != null) return false;
        long remainingMs = cooldowns.remainingMs(player, LOOKUP_COOLDOWN_KEY, LOOKUP_COOLDOWN_MS);
        replyCooldown(text -> ChatTextActor.reply(actor, text), remainingMs);
        return true;
    }

    public @Nullable CooldownReservation startReport(UUID reporter, Consumer<ChatText> reply, ReportTicket ticket) {
        CooldownReservation reservation = reserve(reporter, reply, ticket.kind());
        if (reservation != null) ReportVoice.reported(ticket.getTarget().getUuid());
        return reservation;
    }

    public void submitReport(UUID reporter, Consumer<ChatText> reply, ReportTicket ticket,
                             CooldownReservation reservation, CompletableFuture<EvidenceCapture> evidence,
                             Consumer<String> onCreated) {
        submitTicket(reporter, reply, ticket.kind(), reservation,
                () -> evidence.thenCompose(captured ->
                        httpClientHolder.getClient().createTicket(ticket.withEvidence(captured).toRequest())),
                true, onCreated);
    }

    public void submitPlayerFormTicket(CommandActor actor, TicketKind kind, @Nullable String titlePrefix) {
        Consumer<ChatText> reply = text -> ChatTextActor.reply(actor, text);
        AbstractPlayer player = platform.getAbstractPlayer(actor.uniqueId());
        if (player == null) {
            reply.accept(localeManager.text("general.player_not_found"));
            return;
        }
        CooldownReservation reservation = reserve(player.getUuid(), reply, kind);
        if (reservation == null) return;

        CreateTicketRequest request = CreateTicketRequest.builder()
            .creatorUuid(player.getUuid().toString())
            .type(kind.ticketType())
            .creatorName(player.getUsername())
            .subject(titlePrefix == null ? null : titlePrefix + player.getUsername())
            .priority(TicketKind.PRIORITY)
            .createdServer(platform.getPlayerServer(player.getUuid()))
            .tags(listOf())
            .build();

        submitTicket(player.getUuid(), reply, kind, reservation,
                () -> httpClientHolder.getClient().createUnfinishedTicket(request), false, ticketId -> {});
    }

    public boolean denySelfReport(CommandActor actor, AbstractPlayer reporter, AbstractPlayer targetPlayer) {
        if (reporter == null || targetPlayer == null) return false;
        if (!reporter.getUuid().equals(targetPlayer.getUuid())) return false;

        ChatTextActor.reply(actor, localeManager.text("messages.cannot_report_self"));
        return true;
    }

    private @Nullable CooldownReservation reserve(UUID player, Consumer<ChatText> reply, TicketKind kind) {
        CooldownReservation reservation = cooldowns.tryAcquire(player, cooldownKey(kind), COOLDOWN_MS);
        if (reservation == null) replyCooldown(player, reply, kind);
        return reservation;
    }

    private void replyCooldown(UUID player, Consumer<ChatText> reply, TicketKind kind) {
        replyCooldown(reply, remainingMs(player, kind));
    }

    private void replyCooldown(Consumer<ChatText> reply, long remainingMs) {
        long remainingSeconds = Math.max(1, (remainingMs + 999) / 1000);
        reply.accept(localeManager.text("messages.ticket_cooldown",
                mapOf("seconds", String.valueOf(remainingSeconds))));
    }

    private long remainingMs(UUID player, TicketKind kind) {
        return cooldowns.remainingMs(player, cooldownKey(kind), COOLDOWN_MS);
    }

    private static String cooldownKey(TicketKind kind) {
        return "ticket:" + kind.name();
    }

    private void submitTicket(UUID player, Consumer<ChatText> reply, TicketKind kind, CooldownReservation reservation,
                              Supplier<CompletableFuture<CreateTicketResponse>> submitter, boolean finished,
                              Consumer<String> onCreated) {
        String startKey = finished ? "messages.submitting" : "messages.creating";
        reply.accept(localeManager.text(startKey, mapOf("type", kind.inlineName(localeManager))));

        Futures.whenComplete(started(submitter), (response, failure) -> {
            String ticketId = response != null && response.isSuccess() ? response.getTicketId() : null;
            if (response != null && ticketId != null) {
                onCreated.accept(ticketId);
                handleTicketSuccess(player, reply, ticketId, response.getPublicUrl(), kind, finished);
                return;
            }
            reservation.release();
            Throwable cause = failure == null ? null : Throwables.rootCause(failure);
            if (cause instanceof PanelUnavailableException) {
                reply.accept(ApiFailures.unavailable(localeManager, (PanelUnavailableException) cause));
                return;
            }
            String error = cause != null ? cause.getMessage() : response != null ? response.getMessage() : null;
            handleTicketFailure(reply, kind, error, finished);
        }, platform.getLogger());
    }

    private static CompletableFuture<CreateTicketResponse> started(Supplier<CompletableFuture<CreateTicketResponse>> submitter) {
        try {
            return submitter.get();
        } catch (RuntimeException notStarted) {
            return failedFuture(notStarted);
        }
    }

    private void handleTicketSuccess(UUID player, Consumer<ChatText> reply, String ticketId, @Nullable String publicUrl,
                                     TicketKind kind, boolean finished) {
        String successKey = finished ? "messages.success" : "messages.created";
        reply.accept(localeManager.text(successKey, mapOf("type", kind.displayName(localeManager))));
        reply.accept(localeManager.text("messages.ticket_id", mapOf("ticketId", ticketId)));

        ChatText label = finished
                ? localeManager.text("messages.view_ticket_label")
                : localeManager.text("messages.complete_form_label", mapOf("type", kind.inlineName(localeManager)));
        sendTicketLink(player, label, ticketId, publicUrl);
    }

    private void handleTicketFailure(Consumer<ChatText> reply, TicketKind kind, @Nullable String errorMessage, boolean finished) {
        String failureKey = finished ? "messages.failed_submit" : "messages.failed_create";
        reply.accept(localeManager.text(failureKey,
                mapOf("type", kind.inlineName(localeManager), "error", localeManager.sanitizeErrorMessage(errorMessage))));
        reply.accept(localeManager.text("messages.try_again"));
    }

    public void sendTicketLink(CommandActor actor, ChatText label, String ticketId, @Nullable String publicUrl) {
        if (publicUrl == null || publicUrl.isEmpty()) return;
        if (CommandUtil.isConsole(actor)) {
            ChatTextActor.reply(actor, localeManager.text("messages.console_ticket_url", mapOf("message", label, "url", publicUrl)));
            return;
        }
        sendTicketLink(actor.uniqueId(), label, ticketId, publicUrl);
    }

    public void sendTicketLink(UUID playerUuid, ChatText label, String ticketId, @Nullable String publicUrl) {
        if (publicUrl == null || publicUrl.isEmpty()) return;
        ChatText message = label.append(ChatText.literal(": ")).colored(NamedColor.GRAY)
                .append(localeManager.text("messages.click_to_view")
                        .colored(NamedColor.AQUA)
                        .decorated(Decoration.UNDERLINED)
                        .onClick(TextClick.openUrl(publicUrl))
                        .withHover(localeManager.text("messages.click_to_view_hover", mapOf("ticketId", ticketId))));
        platform.runOnMainThread(() -> platform.sendMessage(playerUuid, message));
    }
}
