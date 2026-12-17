package gg.modl.minecraft.spigot.features.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.link.ProxyCommandRelay;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.spigot.SpigotChat;
import gg.modl.minecraft.spigot.command.SpigotCommandOrigins;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class ProxyCmdCommand implements CommandExecutor {
    private final ProxyCommandRelay relay;
    private final SpigotCommandOrigins origins;
    private final Supplier<CommandSender> serverConsole;

    public ProxyCmdCommand(FeaturesLocaleManager localeManager, PluginLogger logger, FeatureScheduler scheduler,
                           CoreLink coreLink, SpigotCommandOrigins origins, Supplier<CommandSender> serverConsole) {
        this.relay = new ProxyCommandRelay(localeManager, logger, scheduler, coreLink);
        this.origins = origins;
        this.serverConsole = serverConsole;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        relay.relay(new BukkitSender(sender, origins.of(sender), serverConsole), String.join(" ", args));
        return true;
    }

    private static final class BukkitSender implements ProxyCommandRelay.Sender {
        private final CommandSender sender;
        private final CommandOrigin origin;
        private final Supplier<CommandSender> serverConsole;

        private BukkitSender(CommandSender sender, CommandOrigin origin, Supplier<CommandSender> serverConsole) {
            this.sender = sender;
            this.origin = origin;
            this.serverConsole = serverConsole;
        }

        @Override
        public CommandOrigin origin() {
            return origin;
        }

        @Override
        public void reply(String message) {
            SpigotChat.send(sender, message);
        }

        @Override
        public Consumer<String> answerRecipient() {
            CommandSender recipient = ProxyCommandRelay.answersElsewhere(origin()) ? serverConsole.get() : sender;
            return message -> SpigotChat.send(recipient, message);
        }
    }
}
