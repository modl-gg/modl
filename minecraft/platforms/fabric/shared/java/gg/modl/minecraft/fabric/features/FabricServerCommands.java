package gg.modl.minecraft.fabric.features;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.fabric.FabricServer;
import gg.modl.minecraft.fabric.command.CommandOrigins;
import gg.modl.minecraft.fabric.command.ServerSources;
import gg.modl.minecraft.fabric.compat.CommandNodeTypes;
import gg.modl.minecraft.fabric.compat.Operators;
import gg.modl.minecraft.fabric.text.Replies;
import gg.modl.minecraft.features.FeaturesReloadPolicy;
import gg.modl.minecraft.features.FeaturesReloadPresenter;
import gg.modl.minecraft.features.link.ProxyCommandRelay;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Predicate;

public final class FabricServerCommands {
    private static final String RELOAD = "reload";
    private static final String COMMAND_LINE = "command";

    private volatile @Nullable FeaturesReloadPresenter reloads;
    private volatile @Nullable ProxyCommandRelay proxyCommands;

    public void listenForDispatchers() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> register(dispatcher));
    }

    void serveReloads(FeaturesReloadPresenter presenter) {
        reloads = presenter;
    }

    void serveProxyCommands(ProxyCommandRelay relay) {
        proxyCommands = relay;
    }

    void clear() {
        reloads = null;
        proxyCommands = null;
    }

    private void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        Predicate<CommandSourceStack> reloading = source -> reloads != null;
        Predicate<CommandSourceStack> relaying = source -> proxyCommands != null;
        Predicate<CommandSourceStack> reloadRequirement = ServerSources.requirement(reloading);
        Predicate<CommandSourceStack> relayRequirement = ServerSources.requirement(relaying);
        dispatcher.register(LiteralArgumentBuilder.<CommandSourceStack>literal("modlserver")
                .requires(reloadRequirement)
                .executes(ServerSources.command(reloading, this::reloadUsage))
                .then(LiteralArgumentBuilder.<CommandSourceStack>literal(RELOAD)
                        .requires(reloadRequirement)
                        .executes(ServerSources.command(reloading, this::reload))));
        dispatcher.register(LiteralArgumentBuilder.<CommandSourceStack>literal("proxycmd")
                .requires(relayRequirement)
                .executes(ServerSources.command(relaying, context -> relay(context, "")))
                .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument(COMMAND_LINE, CommandNodeTypes.greedyString())
                        .requires(relayRequirement)
                        .executes(ServerSources.command(relaying,
                                context -> relay(context, StringArgumentType.getString(context, COMMAND_LINE))))));
    }

    private int reloadUsage(CommandContext<CommandSourceStack> context) {
        FeaturesReloadPresenter presenter = reloads;
        if (presenter == null) return 0;
        CommandSourceStack source = context.getSource();
        reply(source, mayReload(source) ? presenter.usage() : presenter.noPermission());
        return 1;
    }

    private int reload(CommandContext<CommandSourceStack> context) {
        FeaturesReloadPresenter presenter = reloads;
        if (presenter == null) return 0;
        CommandSourceStack source = context.getSource();
        if (!mayReload(source)) {
            reply(source, presenter.noPermission());
            return 0;
        }
        presenter.reload(message -> reply(source, message));
        return 1;
    }

    private static boolean mayReload(CommandSourceStack source) {
        return FeaturesReloadPolicy.admits(CommandOrigins.of(source), () -> Operators.isOperator(source));
    }

    private int relay(CommandContext<CommandSourceStack> context, String commandLine) {
        ProxyCommandRelay relay = proxyCommands;
        if (relay == null) return 0;
        relay.relay(new SourceSender(context.getSource()), commandLine);
        return 1;
    }

    private static void reply(CommandSourceStack source, ChatText message) {
        Replies.send(source, message);
    }

    private static final class SourceSender implements ProxyCommandRelay.Sender {
        private final CommandSourceStack source;
        private final CommandOrigin origin;

        private SourceSender(CommandSourceStack source) {
            this.source = source;
            this.origin = CommandOrigins.of(source);
        }

        @Override
        public CommandOrigin origin() {
            return origin;
        }

        @Override
        public void reply(ChatText message) {
            FabricServerCommands.reply(source, message);
        }

        @Override
        public Consumer<ChatText> answerRecipient() {
            if (!ProxyCommandRelay.answersElsewhere(origin())) return this::reply;
            MinecraftServer server = source.getServer();
            return message -> Replies.send(FabricServer.consoleSource(server), message);
        }
    }
}
