package gg.modl.minecraft.paper.features.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import gg.modl.minecraft.core.network.MemberAction;
import gg.modl.minecraft.core.network.MemberActionOutcome;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import lombok.RequiredArgsConstructor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;

import java.util.Locale;
import java.util.Map;

@RequiredArgsConstructor
public class ProxyCmdCommand {
    private final FeaturesLocaleManager localeManager;
    private final PluginLogger logger;
    private final FeatureScheduler scheduler;
    private final CoreLink coreLink;

    public LiteralCommandNode<CommandSourceStack> create() {
        return Commands.literal("proxycmd")
                .then(Commands.argument("command", StringArgumentType.greedyString())
                        .executes(ctx -> proxycmd(
                                ctx.getSource().getSender(),
                                StringArgumentType.getString(ctx, "command")
                        ))
                )
                .build();
    }

    public int proxycmd(CommandSender sender, String command) {
        if (!isConsole(sender)) {
            sender.sendRichMessage(localeManager.getMessage("command.proxycmd.console_only"));
            return 0;
        }

        if (!coreLink.isConnected()) {
            sender.sendRichMessage(localeManager.getMessage("command.proxycmd.not_connected"));
            return 0;
        }

        logger.info("Forwarded /" + rootOf(command) + " to the proxy.");
        coreLink.send(MemberAction.proxyCommand(command),
                outcome -> scheduler.runOnMainThread(() -> sender.sendRichMessage(reply(outcome, command))));

        return Command.SINGLE_SUCCESS;
    }

    private static boolean isConsole(CommandSender sender) {
        return sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender;
    }

    private String reply(MemberActionOutcome outcome, String commandLine) {
        return switch (outcome) {
            case ACCEPTED -> localeManager.getMessage("command.proxycmd.sent", Map.of("command", commandLine));
            case DENIED -> localeManager.getMessage("command.proxycmd.refused", Map.of("command", commandLine));
            case NOT_PERMITTED -> localeManager.getMessage("command.proxycmd.disabled");
            case NO_CORE -> localeManager.getMessage("command.proxycmd.no_answer");
            case RATE_LIMITED -> localeManager.getMessage("command.proxycmd.rate_limited");
            case INVALID -> localeManager.getMessage("command.proxycmd.invalid", Map.of("command", commandLine));
        };
    }

    static String rootOf(String commandLine) {
        String firstToken = commandLine.trim().split("\\s+", 2)[0];
        String withoutSlash = firstToken.startsWith("/") ? firstToken.substring(1) : firstToken;
        return withoutSlash.toLowerCase(Locale.ROOT);
    }
}
