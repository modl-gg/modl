package gg.modl.minecraft.fabric.features;

import gg.modl.minecraft.fabric.FabricServer;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import gg.modl.minecraft.fabric.compat.Operators;
import gg.modl.minecraft.fabric.mixin.CommandSourceStackAccess;
import gg.modl.minecraft.fabric.text.FabricText;
import gg.modl.minecraft.features.FeaturesReloadPresenter;
import gg.modl.minecraft.features.link.ProxyCommandRelay;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.rcon.RconConsoleSource;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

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
        dispatcher.register(LiteralArgumentBuilder.<CommandSourceStack>literal("modlserver")
                .requires(source -> reloads != null)
                .executes(this::reloadUsage)
                .then(LiteralArgumentBuilder.<CommandSourceStack>literal(RELOAD).executes(this::reload)));
        dispatcher.register(LiteralArgumentBuilder.<CommandSourceStack>literal("proxycmd")
                .requires(source -> proxyCommands != null)
                .executes(context -> relay(context, ""))
                .then(RequiredArgumentBuilder.<CommandSourceStack, String>argument(COMMAND_LINE, StringArgumentType.greedyString())
                        .executes(context -> relay(context, StringArgumentType.getString(context, COMMAND_LINE)))));
    }

    private int reloadUsage(CommandContext<CommandSourceStack> context) {
        FeaturesReloadPresenter presenter = reloads;
        if (presenter == null) return 0;
        reply(context.getSource(), Operators.isOperator(context.getSource()) ? presenter.usage() : presenter.noPermission());
        return 1;
    }

    private int reload(CommandContext<CommandSourceStack> context) {
        FeaturesReloadPresenter presenter = reloads;
        if (presenter == null) return 0;
        CommandSourceStack source = context.getSource();
        if (!Operators.isOperator(source)) {
            reply(source, presenter.noPermission());
            return 0;
        }
        presenter.reload(message -> reply(source, message));
        return 1;
    }

    private int relay(CommandContext<CommandSourceStack> context, String commandLine) {
        ProxyCommandRelay relay = proxyCommands;
        if (relay == null) return 0;
        relay.relay(new SourceSender(context.getSource()), commandLine);
        return 1;
    }

    private static void reply(CommandSourceStack source, String message) {
        source.sendSystemMessage(FabricText.colored(message));
    }

    private static final class SourceSender implements ProxyCommandRelay.Sender {
        private final CommandSourceStack source;

        private SourceSender(CommandSourceStack source) {
            this.source = source;
        }

        @Override
        public boolean isConsole() {
            Object origin = ((CommandSourceStackAccess) source).modl$source();
            return origin instanceof MinecraftServer || origin instanceof RconConsoleSource;
        }

        @Override
        public void reply(String message) {
            FabricServerCommands.reply(source, message);
        }

        @Override
        public boolean answersElsewhere() {
            return ((CommandSourceStackAccess) source).modl$source() instanceof RconConsoleSource;
        }

        @Override
        public Consumer<String> answerRecipient() {
            if (!answersElsewhere()) return this::reply;
            MinecraftServer server = source.getServer();
            return message -> FabricServer.consoleSource(server).sendSystemMessage(FabricText.colored(message));
        }
    }
}
