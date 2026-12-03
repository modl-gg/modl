package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.command.RequiresPermission;
import gg.modl.minecraft.core.command.StaffOnly;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.staff.action.FreezeActions;
import gg.modl.minecraft.core.staff.action.StaffActors;
import gg.modl.minecraft.core.util.Permissions;
import lombok.RequiredArgsConstructor;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.annotation.Description;
import revxrsal.commands.command.CommandActor;

@Command("freeze") @StaffOnly @RequiredArgsConstructor
public class FreezeCommand {
    private final FreezeActions freezeActions;
    private final PlayerTargets targets;

    @Description("Freeze or unfreeze a player")
    @RequiresPermission(Permissions.MOD_ACTIONS)
    public void onFreeze(CommandActor actor, PlayerName target) {
        targets.withPlayer(actor, target, player -> freezeActions.toggle(StaffActors.of(actor), player));
    }
}
