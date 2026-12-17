package gg.modl.minecraft.fabric.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.compat.TestRequirements;
import gg.modl.minecraft.fabric.FabricServer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import revxrsal.commands.Lamp;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.command.CommandActor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class RegisteredCommandRequirementsTest {
    private static final String ROOT = "modltest";

    private static CommandDispatcher<CommandSourceStack> dispatcher;

    @BeforeAll
    static void registerTheCommands() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        PluginLogger logger = mock(PluginLogger.class);
        FabricCommands commands = new FabricCommands(new FabricServer(logger), logger);
        commands.listenForDispatchers();
        Lamp<FabricCommandActor> lamp = commands.buildLamp(builder -> {
        });
        lamp.register(new SampleCommands());
        commands.register(lamp);
        dispatcher = new CommandDispatcher<>();
        CommandRegistrationCallback.EVENT.invoker().register(dispatcher, null, null);
    }

    @Test
    void aDataPackFunctionWithModlCommandsCompiles() throws ReflectiveOperationException {
        CommandSourceStack compilingFunctions = TestSourceStacks.withoutServer();

        for (CommandNode<CommandSourceStack> node : TestSourceStacks.nodesUnder(dispatcher, ROOT)) {
            assertTrue(TestRequirements.admits(node, compilingFunctions), node.getUsageText());
        }
    }

    @Test
    void nothingRunsOnAStackWithoutAServer() throws ReflectiveOperationException, CommandSyntaxException {
        CommandSourceStack withoutServer = TestSourceStacks.withoutServer();
        int executable = 0;

        for (CommandNode<CommandSourceStack> node : TestSourceStacks.nodesUnder(dispatcher, ROOT)) {
            if (node.getCommand() == null) continue;
            executable++;
            assertEquals(0, TestSourceStacks.run(dispatcher, node, withoutServer), node.getUsageText());
        }
        assertTrue(executable > 0);
    }

    @Test
    void everyModlNodeAdmitsTheConsoleWithoutAnEntity() throws ReflectiveOperationException {
        CommandSourceStack console = TestSourceStacks.withoutEntity(mock(MinecraftServer.class));

        for (CommandNode<CommandSourceStack> node : TestSourceStacks.nodesUnder(dispatcher, ROOT)) {
            assertTrue(TestRequirements.admits(node, console), node.getUsageText());
        }
    }

    public static final class SampleCommands {
        @Command(ROOT)
        public void root(CommandActor actor) {
            actor.reply(ROOT);
        }

        @Command(ROOT + " ban")
        public void ban(CommandActor actor, String target, int days) {
            actor.reply(target + days);
        }

        @Command(ROOT + " note")
        public void note(CommandActor actor, String target, String text) {
            actor.reply(target + text);
        }
    }
}
