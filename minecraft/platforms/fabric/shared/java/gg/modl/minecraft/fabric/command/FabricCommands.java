package gg.modl.minecraft.fabric.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import gg.modl.minecraft.core.command.brigadier.LampInputTree;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.FabricServer;
import gg.modl.minecraft.fabric.compat.CommandNodeTypes;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;
import revxrsal.commands.Lamp;
import revxrsal.commands.brigadier.BrigadierConverter;
import revxrsal.commands.brigadier.BrigadierParser;
import revxrsal.commands.brigadier.types.ArgumentTypes;
import revxrsal.commands.command.CommandActor;
import revxrsal.commands.command.ExecutableCommand;
import revxrsal.commands.node.ParameterNode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

public final class FabricCommands {
    private final FabricServer server;
    private final PluginLogger logger;
    private final List<LiteralCommandNode<CommandSourceStack>> owned = new ArrayList<>();
    private volatile boolean active;
    private @Nullable CommandDispatcher<CommandSourceStack> dispatcher;

    public FabricCommands(FabricServer server, PluginLogger logger) {
        this.server = server;
        this.logger = logger;
    }

    public void listenForDispatchers() {
        CommandRegistrationCallback.EVENT.register((built, registryAccess, environment) -> dispatcherBuilt(built));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public Lamp<FabricCommandActor> buildLamp(Consumer<Lamp.Builder<? extends CommandActor>> configurator) {
        Lamp.Builder<FabricCommandActor> builder = Lamp.<FabricCommandActor>builder()
                .defaultMessageSender(FabricCommandActor::sendRawMessage)
                .defaultErrorSender(FabricCommandActor::sendRawError);
        configurator.accept((Lamp.Builder) builder);
        return builder.build();
    }

    @SuppressWarnings("unchecked")
    public CommandActor networkConsoleActor(Lamp<? extends CommandActor> lamp, NetworkConsoleRun run) {
        MinecraftServer running = server.current();
        if (running == null) throw new IllegalStateException("a network console command arrived before the server started");
        return new FabricNetworkConsoleActor(FabricServer.consoleSource(running), (Lamp<FabricCommandActor>) lamp, run);
    }

    @SuppressWarnings("unchecked")
    public void register(Lamp<? extends CommandActor> lamp) {
        Lamp<FabricCommandActor> fabricLamp = (Lamp<FabricCommandActor>) lamp;
        Converter converter = new Converter();
        BrigadierParser<CommandSourceStack, FabricCommandActor> parser = new BrigadierParser<>(converter);
        RootCommandNode<CommandSourceStack> root = new RootCommandNode<>();
        for (ExecutableCommand<FabricCommandActor> command : fabricLamp.registry()) {
            BrigadierParser.addChild(root, parser.createNode(command));
        }
        LampInputTree<CommandSourceStack> inputTree = new LampInputTree<>(parser.createAction(fabricLamp));
        List<LiteralCommandNode<CommandSourceStack>> nodes = new ArrayList<>();
        for (CommandNode<CommandSourceStack> node : root.getChildren()) {
            if (node instanceof LiteralCommandNode<CommandSourceStack> literal) nodes.add(gated(inputTree.complete(literal)));
        }
        CommandDispatcher<CommandSourceStack> current;
        synchronized (this) {
            owned.clear();
            owned.addAll(nodes);
            active = true;
            current = dispatcher;
        }
        if (current != null) install(current, nodes);
        refreshClients();
    }

    public void unregister(Lamp<? extends CommandActor> lamp) {
        synchronized (this) {
            active = false;
            owned.clear();
        }
        lamp.unregisterAllCommands();
        refreshClients();
    }

    public Collection<String> namesOf(String label) {
        CommandDispatcher<CommandSourceStack> current;
        synchronized (this) {
            current = dispatcher;
        }
        if (current == null) return Collections.singleton(label);
        CommandNode<CommandSourceStack> node = current.getRoot().getChild(label);
        if (node == null) return Collections.singleton(label);
        CommandNode<CommandSourceStack> target = node.getRedirect() != null ? node.getRedirect() : node;
        Set<String> names = new LinkedHashSet<>();
        names.add(label);
        for (CommandNode<CommandSourceStack> sibling : current.getRoot().getChildren()) {
            if (sibling == target || sibling.getRedirect() == target) names.add(sibling.getName());
        }
        return Collections.unmodifiableSet(names);
    }

    private void dispatcherBuilt(CommandDispatcher<CommandSourceStack> built) {
        List<LiteralCommandNode<CommandSourceStack>> nodes;
        synchronized (this) {
            dispatcher = built;
            nodes = active ? new ArrayList<>(owned) : Collections.<LiteralCommandNode<CommandSourceStack>>emptyList();
        }
        install(built, nodes);
    }

    private void install(CommandDispatcher<CommandSourceStack> target, List<LiteralCommandNode<CommandSourceStack>> nodes) {
        RootCommandNode<CommandSourceStack> root = target.getRoot();
        for (LiteralCommandNode<CommandSourceStack> node : nodes) {
            if (!BrigadierChildren.remove(root, node.getName())) {
                logger.warning("modl could not replace the existing /" + node.getName() + " command");
                continue;
            }
            root.addChild(node);
        }
    }

    private LiteralCommandNode<CommandSourceStack> gated(LiteralCommandNode<CommandSourceStack> node) {
        Predicate<CommandSourceStack> requirement = node.getRequirement();
        Predicate<CommandSourceStack> check = source -> active && requirement.test(source);
        LiteralArgumentBuilder<CommandSourceStack> root = node.createBuilder();
        onServer(root, check, node.getCommand());
        IdentityHashMap<CommandNode<CommandSourceStack>, CommandNode<CommandSourceStack>> copies = new IdentityHashMap<>();
        for (CommandNode<CommandSourceStack> child : node.getChildren()) root.then(rebuilt(child, copies));
        return root.build();
    }

    private static CommandNode<CommandSourceStack> rebuilt(CommandNode<CommandSourceStack> node,
                                                           IdentityHashMap<CommandNode<CommandSourceStack>, CommandNode<CommandSourceStack>> copies) {
        CommandNode<CommandSourceStack> copied = copies.get(node);
        if (copied != null) return copied;
        if (node.getRedirect() != null) throw new IllegalArgumentException("The command node " + node.getName() + " redirects, which modl does not rebuild");
        ArgumentBuilder<CommandSourceStack, ?> builder = builderOf(node);
        onServer(builder, node.getRequirement(), node.getCommand());
        for (CommandNode<CommandSourceStack> child : node.getChildren()) builder.then(rebuilt(child, copies));
        CommandNode<CommandSourceStack> built = builder.build();
        copies.put(node, built);
        return built;
    }

    private void refreshClients() {
        server.execute(() -> {
            MinecraftServer running = server.current();
            if (running == null) return;
            for (ServerPlayer player : running.getPlayerList().getPlayers()) running.getCommands().sendCommands(player);
        });
    }

    private static ArgumentBuilder<CommandSourceStack, ?> builderOf(CommandNode<CommandSourceStack> node) {
        if (!(node instanceof ArgumentCommandNode<CommandSourceStack, ?> argument)) return node.createBuilder();
        RequiredArgumentBuilder<CommandSourceStack, ?> builder = RequiredArgumentBuilder.argument(argument.getName(),
                CommandNodeTypes.argument(argument.getType()));
        builder.suggests(CommandNodeTypes.suggestions(argument.getCustomSuggestions()));
        return builder;
    }

    private static void onServer(ArgumentBuilder<CommandSourceStack, ?> builder, Predicate<CommandSourceStack> check,
                                 @Nullable Command<CommandSourceStack> command) {
        builder.requires(ServerSources.requirement(check));
        if (command != null) builder.executes(ServerSources.command(check, command));
    }

    private static final class Converter implements BrigadierConverter<FabricCommandActor, CommandSourceStack> {
        private final ArgumentTypes<FabricCommandActor> argumentTypes = ArgumentTypes.<FabricCommandActor>builder().build();

        @Override
        public ArgumentType<?> getArgumentType(ParameterNode<FabricCommandActor, ?> parameter) {
            return argumentTypes.type(parameter);
        }

        @Override
        public FabricCommandActor createActor(CommandSourceStack source, Lamp<FabricCommandActor> lamp) {
            return new FabricCommandActor(source, CommandOrigins.of(source), lamp);
        }
    }
}
