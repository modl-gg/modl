package gg.modl.minecraft.modded.adapter;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public interface ServerEvents {
    void serverStarted(MinecraftServer server);

    void serverStopping();

    void serverTick();

    void playerJoined(ServerPlayer player);

    void playerLeft(ServerPlayer player);

    void commandsRegistered(CommandDispatcher<CommandSourceStack> dispatcher);
}
