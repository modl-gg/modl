package gg.modl.minecraft.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import gg.modl.minecraft.core.command.ConnectedPlayers;
import gg.modl.minecraft.core.command.ConsoleDispatch;
import revxrsal.commands.Lamp;
import revxrsal.commands.velocity.actor.ActorFactory;
import revxrsal.commands.velocity.actor.VelocityCommandActor;

final class VelocityActors implements ActorFactory<VelocityCommandActor> {
    private final VelocityConsoleInput consoleInput;
    private final ConnectedPlayers<Player> players;

    VelocityActors(VelocityConsoleInput consoleInput, ConnectedPlayers<Player> players) {
        this.consoleInput = consoleInput;
        this.players = players;
    }

    @Override
    public VelocityCommandActor create(CommandSource source, Lamp<VelocityCommandActor> lamp) {
        return new SectionCodeVelocityActor(source, SectionCodeVelocityActor.originOf(source, players, () -> ConsoleDispatch.OTHER), lamp);
    }

    VelocityCommandActor running(CommandSource source, String input, Lamp<VelocityCommandActor> lamp) {
        return new SectionCodeVelocityActor(source, SectionCodeVelocityActor.originOf(source, players, () -> consoleInput.dispatch(input)), lamp);
    }
}
