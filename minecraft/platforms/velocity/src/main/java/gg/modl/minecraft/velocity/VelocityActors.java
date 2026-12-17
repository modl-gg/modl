package gg.modl.minecraft.velocity;

import com.velocitypowered.api.command.CommandSource;
import gg.modl.minecraft.core.command.ConsoleDispatch;
import revxrsal.commands.Lamp;
import revxrsal.commands.velocity.actor.ActorFactory;
import revxrsal.commands.velocity.actor.VelocityCommandActor;

final class VelocityActors implements ActorFactory<VelocityCommandActor> {
    private final VelocityConsoleInput consoleInput;

    VelocityActors(VelocityConsoleInput consoleInput) {
        this.consoleInput = consoleInput;
    }

    @Override
    public VelocityCommandActor create(CommandSource source, Lamp<VelocityCommandActor> lamp) {
        return new SectionCodeVelocityActor(source, SectionCodeVelocityActor.originOf(source, () -> ConsoleDispatch.OTHER), lamp);
    }

    VelocityCommandActor running(CommandSource source, String input, Lamp<VelocityCommandActor> lamp) {
        return new SectionCodeVelocityActor(source, SectionCodeVelocityActor.originOf(source, () -> consoleInput.dispatch(input)), lamp);
    }
}
