package gg.modl.minecraft.velocity;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandSource;
import gg.modl.minecraft.core.command.brigadier.LampInputTree;
import revxrsal.commands.Lamp;
import revxrsal.commands.LampVisitor;
import revxrsal.commands.brigadier.BrigadierConverter;
import revxrsal.commands.brigadier.BrigadierParser;
import revxrsal.commands.command.ExecutableCommand;
import revxrsal.commands.node.ParameterNode;
import revxrsal.commands.stream.StringStream;
import revxrsal.commands.velocity.VelocityLampConfig;
import revxrsal.commands.velocity.actor.VelocityCommandActor;

final class VelocityCommandRegistration
        implements LampVisitor<VelocityCommandActor>, BrigadierConverter<VelocityCommandActor, CommandSource> {
    private final VelocityLampConfig<VelocityCommandActor> config;
    private final VelocityActors actors;

    VelocityCommandRegistration(VelocityLampConfig<VelocityCommandActor> config, VelocityActors actors) {
        this.config = config;
        this.actors = actors;
    }

    @Override
    public void visit(Lamp<VelocityCommandActor> lamp) {
        BrigadierParser<CommandSource, VelocityCommandActor> parser = new BrigadierParser<>(this);
        RootCommandNode<CommandSource> root = new RootCommandNode<>();
        for (ExecutableCommand<VelocityCommandActor> command : lamp.registry()) {
            BrigadierParser.addChild(root, parser.createNode(command));
        }
        LampInputTree<CommandSource> inputTree = new LampInputTree<>(dispatch(lamp));
        CommandManager commands = config.server().getCommandManager();
        for (CommandNode<CommandSource> node : root.getChildren()) {
            if (!(node instanceof LiteralCommandNode<CommandSource> literal)) continue;
            commands.register(commands.metaBuilder(literal.getName()).build(), new BrigadierCommand(inputTree.complete(literal)));
        }
    }

    private Command<CommandSource> dispatch(Lamp<VelocityCommandActor> lamp) {
        return context -> {
            String input = context.getInput();
            lamp.dispatch(actors.running(context.getSource(), input, lamp), StringStream.createMutable(input));
            return Command.SINGLE_SUCCESS;
        };
    }

    @Override
    public ArgumentType<?> getArgumentType(ParameterNode<VelocityCommandActor, ?> parameter) {
        return config.argumentTypes().type(parameter);
    }

    @Override
    public VelocityCommandActor createActor(CommandSource sender, Lamp<VelocityCommandActor> lamp) {
        return config.actorFactory().create(sender, lamp);
    }
}
