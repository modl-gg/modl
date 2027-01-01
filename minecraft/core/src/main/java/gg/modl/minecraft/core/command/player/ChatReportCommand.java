package gg.modl.minecraft.core.command.player;

import gg.modl.minecraft.core.command.ChatTextActor;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.CooldownReservation;
import gg.modl.minecraft.core.command.PlayerOnly;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.evidence.EvidenceCapture;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.chat.ChatMessageCache;
import gg.modl.minecraft.core.chat.ReportChatLog;
import gg.modl.minecraft.core.ticket.ReportTicket;
import gg.modl.minecraft.core.ticket.TicketService;
import gg.modl.minecraft.core.ticket.TicketKind;
import gg.modl.minecraft.core.text.ChatText;
import lombok.RequiredArgsConstructor;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

@RequiredArgsConstructor
public class ChatReportCommand {
    private final Platform platform;
    private final LocaleManager localeManager;
    private final ChatMessageCache chatMessageCache;
    private final TicketService ticketUtil;
    private final PlayerTargets targets;

    @Command("chatreport")
    @Description("Report a player for chat violations (automatically includes recent chat logs)")
    @PlayerOnly
    public void chatReport(CommandActor actor, PlayerName target) {
        if (ticketUtil.checkCooldown(actor, TicketKind.CHAT_REPORT)) return;

        AbstractPlayer reporter = platform.getAbstractPlayer(actor.uniqueId());

        if (reporter == null) {
            ChatTextActor.reply(actor, localeManager.text("general.player_not_found"));
            return;
        }

        if (platform.getAbstractPlayer(target.value()) == null && ticketUtil.lookupsTooFast(actor)) return;

        targets.withPlayer(actor, target, targetPlayer -> report(actor, reporter, targetPlayer));
    }

    private void report(CommandActor actor, AbstractPlayer reporter, AbstractPlayer targetPlayer) {
        if (ticketUtil.denySelfReport(actor, reporter, targetPlayer)) return;

        ReportChatLog chatLog = chatMessageCache.getChatLogForReport(targetPlayer.getUuid().toString());

        if (chatLog.isEmpty()) {
            ChatTextActor.reply(actor, localeManager.text("messages.no_chat_logs_available", mapOf("player", targetPlayer.getUsername())));
            return;
        }

        ReportTicket ticket = ReportTicket.builder()
            .reporter(reporter)
            .target(targetPlayer)
            .chatReport(true)
            .chatLog(chatLog)
            .createdServer(platform.getPlayerServer(actor.uniqueId()))
            .build();

        Consumer<ChatText> reply = text -> ChatTextActor.reply(actor, text);
        CooldownReservation reservation = ticketUtil.startReport(reporter.getUuid(), reply, ticket);
        if (reservation == null) return;
        ticketUtil.submitReport(reporter.getUuid(), reply, ticket, reservation,
                CompletableFuture.completedFuture(EvidenceCapture.NONE), ticketId -> {});
    }
}
