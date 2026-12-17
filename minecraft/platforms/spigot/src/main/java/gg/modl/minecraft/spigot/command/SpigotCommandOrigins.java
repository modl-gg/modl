package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.command.ConnectedPlayers;
import org.bukkit.Material;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.CommandMinecart;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class SpigotCommandOrigins {
    private static final Set<Material> COMMAND_BLOCKS = materials("COMMAND", "COMMAND_REPEATING", "COMMAND_CHAIN",
            "COMMAND_BLOCK", "REPEATING_COMMAND_BLOCK", "CHAIN_COMMAND_BLOCK");

    private final CommandBlockExecutors commandBlockExecutors;
    private final SignCommands signs;
    private final DispatchFrames frames;
    private final ConnectedPlayers<Player> players;

    public SpigotCommandOrigins(CommandBlockExecutors commandBlockExecutors, SignCommands signs, ConnectedPlayers<Player> players) {
        this(commandBlockExecutors, signs, DispatchFrames.currentThread(), players);
    }

    SpigotCommandOrigins(CommandBlockExecutors commandBlockExecutors, SignCommands signs, DispatchFrames frames,
                         ConnectedPlayers<Player> players) {
        this.commandBlockExecutors = commandBlockExecutors;
        this.signs = signs;
        this.frames = frames;
        this.players = players;
    }

    public CommandOrigin of(CommandSender sender) {
        DispatchFrames.Dispatch dispatch = frames.current();
        CommandOrigin origin = of(sender, dispatch);
        return signs.refuses(dispatch, origin) ? CommandOrigin.unrecognized() : origin;
    }

    private CommandOrigin of(CommandSender sender, DispatchFrames.Dispatch dispatch) {
        if (sender instanceof ProxiedCommandSender) return proxied((ProxiedCommandSender) sender, dispatch);
        if (sender instanceof Player) return players.originOf((Player) sender, ((Player) sender).getUniqueId());
        if (sender instanceof ConsoleCommandSender) return dispatch.console().origin();
        if (sender instanceof RemoteConsoleCommandSender) return CommandOrigin.remoteConsole();
        if (sender instanceof BlockCommandSender) return commandBlock((BlockCommandSender) sender);
        if (sender instanceof CommandMinecart) return CommandOrigin.commandBlock();
        return CommandOrigin.unrecognized();
    }

    private CommandOrigin commandBlock(BlockCommandSender sender) {
        if (!isCommandBlock(sender)) return CommandOrigin.unrecognized();
        CommandBlockExecutor executor = commandBlockExecutors.executorOf(sender);
        if (!executor.known()) return CommandOrigin.unrecognized();
        Entity entity = executor.entity();
        return entity == null ? CommandOrigin.commandBlock() : CommandOrigin.executedAs(CommandOrigin.commandBlock(), playerId(entity));
    }

    private static boolean isCommandBlock(BlockCommandSender sender) {
        try {
            return COMMAND_BLOCKS.contains(sender.getBlock().getType());
        } catch (RuntimeException | LinkageError unreadable) {
            return false;
        }
    }

    private CommandOrigin proxied(ProxiedCommandSender sender, DispatchFrames.Dispatch dispatch) {
        CommandSender caller = sender.getCaller();
        CommandSender callee = sender.getCallee();
        CommandOrigin issuer = of(caller, dispatch);
        if (callee.equals(caller)) return issuer;
        return CommandOrigin.executedAs(issuer, callee instanceof Entity ? playerId((Entity) callee) : null);
    }

    private static Set<Material> materials(String... names) {
        Set<Material> materials = new HashSet<>();
        for (String name : names) {
            Material material = Material.getMaterial(name);
            if (material != null) materials.add(material);
        }
        return materials;
    }

    private @Nullable UUID playerId(Entity entity) {
        return entity instanceof Player ? players.idOf((Player) entity, entity.getUniqueId()) : null;
    }
}
