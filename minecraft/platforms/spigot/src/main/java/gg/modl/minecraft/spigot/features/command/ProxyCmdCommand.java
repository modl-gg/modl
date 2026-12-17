package gg.modl.minecraft.spigot.features.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.text.ChatText;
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
    private final SpigotChat chat;

    public ProxyCmdCommand(FeaturesLocaleManager localeManager, PluginLogger logger, FeatureScheduler scheduler,
                           CoreLink coreLink, SpigotCommandOrigins origins, Supplier<CommandSender> serverConsole,
                           SpigotChat chat) {
        this.relay = new ProxyCommandRelay(localeManager, logger, scheduler, coreLink);
        this.origins = origins;
        this.serverConsole = serverConsole;
        this.chat = chat;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        relay.relay(new BukkitSender(sender, origins.of(sender), serverConsole, chat), String.join(" ", args));
        return true;
    }

    private static final class BukkitSender implements ProxyCommandRelay.Sender {
        private final CommandSender sender;
        private final CommandOrigin origin;
        private final Supplier<CommandSender> serverConsole;
        private final SpigotChat chat;

        private BukkitSender(CommandSender sender, CommandOrigin origin, Supplier<CommandSender> serverConsole,
                             SpigotChat chat) {
            this.sender = sender;
            this.origin = origin;
            this.serverConsole = serverConsole;
            this.chat = chat;
        }

        @Override
        public CommandOrigin origin() {
            return origin;
        }

        @Override
        public void reply(ChatText message) {
            chat.send(sender, message);
        }

        @Override
        public Consumer<ChatText> answerRecipient() {
            CommandSender recipient = ProxyCommandRelay.answersElsewhere(origin()) ? serverConsole.get() : sender;
            return message -> chat.send(recipient, message);
        }
    }
}
