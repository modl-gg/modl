package gg.modl.minecraft.core.impl.commands.player;

import gg.modl.minecraft.core.command.ConsumeRemaining;
import gg.modl.minecraft.core.command.PlayerOnly;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.staff.action.HackReportActions;
import gg.modl.minecraft.core.staff.action.StaffActors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.annotation.Optional;
import revxrsal.commands.command.CommandActor;

@RequiredArgsConstructor
public class HackReportCommand {
    private final HackReportActions hackReportActions;
    private final PlayerTargets targets;

    @Command("hackreport")
    @Description("Report a player for cheating/hacking")
    @PlayerOnly
    public void report(CommandActor actor, @Named("player") PlayerName target,
                       @Optional @ConsumeRemaining @Nullable String details) {
        targets.withVisibleOnlinePlayer(actor, target,
                targetPlayer -> hackReportActions.report(StaffActors.of(actor), targetPlayer, details));
    }
}
