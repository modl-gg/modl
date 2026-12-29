package gg.modl.minecraft.fabric;

import com.mojang.brigadier.CommandDispatcher;
import gg.modl.minecraft.modded.adapter.GameBootstrap;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CommandRegistrationOrderTest {
    @BeforeAll
    static void bootstrap() {
        GameBootstrap.run();
    }

    @Test
    void aModThatListensLaterStillRegistersItsCommandsBeforeModl() {
        List<String> order = new ArrayList<>();
        FabricModdedLoader.registerCommandsLast((dispatcher, registries, environment) -> order.add("modl"));
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> order.add("another mod"));

        CommandRegistrationCallback.EVENT.invoker().register(new CommandDispatcher<>(), null, Commands.CommandSelection.DEDICATED);

        assertEquals(List.of("another mod", "modl"), order);
    }
}
