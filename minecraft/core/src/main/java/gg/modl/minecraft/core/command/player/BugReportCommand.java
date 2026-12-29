package gg.modl.minecraft.core.command.player;

import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.core.command.PlayerOnly;
import gg.modl.minecraft.core.ticket.TicketService;
import gg.modl.minecraft.core.ticket.TicketKind;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class BugReportCommand {
    private final TicketService ticketUtil;

    @Command("bugreport")
    @Description("Report a bug")
    @PlayerOnly
    public void bugReport(CommandActor actor) {
        ticketUtil.submitPlayerFormTicket(actor, TicketKind.BUG, null);
    }
}
