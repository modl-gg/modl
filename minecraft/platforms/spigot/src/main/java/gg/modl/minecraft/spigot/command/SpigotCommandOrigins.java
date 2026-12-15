package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.CommandMinecart;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

public final class SpigotCommandOrigins {
    private final CommandBlockExecutors commandBlockExecutors;

    public SpigotCommandOrigins(CommandBlockExecutors commandBlockExecutors) {
        this.commandBlockExecutors = commandBlockExecutors;
    }

    public CommandOrigin of(CommandSender sender) {
        if (sender instanceof ProxiedCommandSender) return proxied((ProxiedCommandSender) sender);
        CommandOrigin origin = senderOrigin(sender);
        if (!(sender instanceof BlockCommandSender)) return origin;
        CommandBlockExecutor executor = commandBlockExecutors.executorOf((BlockCommandSender) sender);
        if (!executor.known()) return CommandOrigin.unrecognized();
        Entity entity = executor.entity();
        return entity == null ? origin : CommandOrigin.executedAs(origin, playerId(entity));
    }

    public static CommandOrigin senderOrigin(CommandSender sender) {
        if (sender instanceof Player) return CommandOrigin.player(((Player) sender).getUniqueId());
        if (sender instanceof ConsoleCommandSender) return CommandOrigin.serverConsole();
        if (sender instanceof RemoteConsoleCommandSender) return CommandOrigin.remoteConsole();
        if (sender instanceof BlockCommandSender || sender instanceof CommandMinecart) return CommandOrigin.commandBlock();
        return CommandOrigin.unrecognized();
    }

    private CommandOrigin proxied(ProxiedCommandSender sender) {
        CommandSender caller = sender.getCaller();
        CommandSender callee = sender.getCallee();
        CommandOrigin issuer = of(caller);
        if (callee.equals(caller)) return issuer;
        return CommandOrigin.executedAs(issuer, callee instanceof Entity ? playerId((Entity) callee) : null);
    }

    private static @Nullable UUID playerId(Entity entity) {
        return entity instanceof Player ? entity.getUniqueId() : null;
    }
}
