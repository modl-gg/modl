package gg.modl.minecraft.spigot.features.command;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.link.ProxyCommandRelay;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class ProxyCmdCommand implements CommandExecutor {
    private final ProxyCommandRelay relay;
    private final Supplier<CommandSender> serverConsole;

    public ProxyCmdCommand(FeaturesLocaleManager localeManager, PluginLogger logger, FeatureScheduler scheduler,
                           CoreLink coreLink, Supplier<CommandSender> serverConsole) {
        this.relay = new ProxyCommandRelay(localeManager, logger, scheduler, coreLink);
        this.serverConsole = serverConsole;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        relay.relay(new BukkitSender(sender, serverConsole), String.join(" ", args));
        return true;
    }

    private static final class BukkitSender implements ProxyCommandRelay.Sender {
        private final CommandSender sender;
        private final Supplier<CommandSender> serverConsole;

        private BukkitSender(CommandSender sender, Supplier<CommandSender> serverConsole) {
            this.sender = sender;
            this.serverConsole = serverConsole;
        }

        @Override
        public boolean isConsole() {
            return sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender;
        }

        @Override
        public void reply(String message) {
            sender.sendMessage(message);
        }

        @Override
        public boolean answersElsewhere() {
            return sender instanceof RemoteConsoleCommandSender;
        }

        @Override
        public Consumer<String> answerRecipient() {
            CommandSender recipient = answersElsewhere() ? serverConsole.get() : sender;
            return recipient::sendMessage;
        }
    }
}
