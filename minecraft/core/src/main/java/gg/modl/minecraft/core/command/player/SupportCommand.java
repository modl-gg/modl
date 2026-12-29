package gg.modl.minecraft.core.command.player;

import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.command.CommandActor;
import gg.modl.minecraft.core.command.PlayerOnly;
import gg.modl.minecraft.core.ticket.TicketService;
import gg.modl.minecraft.core.ticket.TicketKind;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class SupportCommand {
    private final TicketService ticketUtil;

    @Command("support")
    @Description("Request support")
    @PlayerOnly
    public void supportRequest(CommandActor actor) {
        ticketUtil.submitPlayerFormTicket(actor, TicketKind.SUPPORT, null);
    }
}
