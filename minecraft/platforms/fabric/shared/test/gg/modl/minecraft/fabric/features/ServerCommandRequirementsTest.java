package gg.modl.minecraft.fabric.features;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import gg.modl.minecraft.fabric.command.TestSourceStacks;
import gg.modl.minecraft.fabric.compat.TestRequirements;
import gg.modl.minecraft.features.FeaturesReloadPresenter;
import gg.modl.minecraft.features.link.ProxyCommandRelay;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class ServerCommandRequirementsTest {
    private static final List<String> ROOTS = Arrays.asList("modlserver", "proxycmd");

    private static CommandDispatcher<CommandSourceStack> dispatcher;

    @BeforeAll
    static void registerTheCommands() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        FabricServerCommands commands = new FabricServerCommands();
        commands.serveReloads(mock(FeaturesReloadPresenter.class));
        commands.serveProxyCommands(mock(ProxyCommandRelay.class));
        commands.listenForDispatchers();
        dispatcher = new CommandDispatcher<>();
        CommandRegistrationCallback.EVENT.invoker().register(dispatcher, null, null);
    }

    @Test
    void aDataPackFunctionWithServerCommandsCompiles() throws ReflectiveOperationException {
        CommandSourceStack compilingFunctions = TestSourceStacks.withoutServer();

        for (String root : ROOTS) {
            for (CommandNode<CommandSourceStack> node : TestSourceStacks.nodesUnder(dispatcher, root)) {
                assertTrue(TestRequirements.admits(node, compilingFunctions), node.getUsageText());
            }
        }
    }

    @Test
    void noServerCommandRunsOnAStackWithoutAServer() throws ReflectiveOperationException, CommandSyntaxException {
        CommandSourceStack withoutServer = TestSourceStacks.withoutServer();

        for (String root : ROOTS) {
            for (CommandNode<CommandSourceStack> node : TestSourceStacks.nodesUnder(dispatcher, root)) {
                assertEquals(0, TestSourceStacks.run(dispatcher, node, withoutServer), node.getUsageText());
            }
        }
    }

    @Test
    void everyServerCommandNodeAdmitsTheConsoleWithoutAnEntity() throws ReflectiveOperationException {
        CommandSourceStack console = TestSourceStacks.withoutEntity(mock(MinecraftServer.class));

        for (String root : ROOTS) {
            for (CommandNode<CommandSourceStack> node : TestSourceStacks.nodesUnder(dispatcher, root)) {
                assertTrue(TestRequirements.admits(node, console), node.getUsageText());
            }
        }
    }
}
