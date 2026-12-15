package gg.modl.minecraft.features.link;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.network.MemberAction;
import gg.modl.minecraft.core.network.MemberActionOutcome;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;

import java.util.Locale;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class ProxyCommandRelay {
    private final FeaturesLocaleManager localeManager;
    private final PluginLogger logger;
    private final FeatureScheduler scheduler;
    private final CoreLink coreLink;

    public ProxyCommandRelay(FeaturesLocaleManager localeManager, PluginLogger logger, FeatureScheduler scheduler,
                             CoreLink coreLink) {
        this.localeManager = localeManager;
        this.logger = logger;
        this.scheduler = scheduler;
        this.coreLink = coreLink;
    }

    public void relay(Sender sender, String commandLine) {
        CommandOrigin origin = sender.origin();
        if (!origin.isServerOrRemoteConsole()) {
            sender.reply(localeManager.getMessage("command.proxycmd.console_only"));
            return;
        }
        if (commandLine.trim().isEmpty()) {
            sender.reply(localeManager.getMessage("command.proxycmd.usage"));
            return;
        }
        if (!coreLink.isConnected()) {
            sender.reply(localeManager.getMessage("command.proxycmd.not_connected"));
            return;
        }
        logger.info("Forwarded /" + rootOf(commandLine) + " to the proxy.");
        Consumer<String> answerTo = sender.answerRecipient();
        if (answersElsewhere(origin)) {
            sender.reply(localeManager.getMessage("command.proxycmd.forwarded", mapOf("command", commandLine)));
        }
        coreLink.send(MemberAction.proxyCommand(commandLine),
                outcome -> scheduler.runOnMainThread(() -> answerTo.accept(reply(outcome, commandLine))));
    }

    public String usage() {
        return localeManager.getMessage("command.proxycmd.usage");
    }

    private String reply(MemberActionOutcome outcome, String commandLine) {
        switch (outcome) {
            case ACCEPTED:
                return localeManager.getMessage("command.proxycmd.sent", mapOf("command", commandLine));
            case DENIED:
                return localeManager.getMessage("command.proxycmd.refused", mapOf("command", commandLine));
            case NOT_PERMITTED:
                return localeManager.getMessage("command.proxycmd.disabled");
            case NO_CORE:
                return localeManager.getMessage("command.proxycmd.no_answer");
            case RATE_LIMITED:
                return localeManager.getMessage("command.proxycmd.rate_limited");
            case INVALID:
                return localeManager.getMessage("command.proxycmd.invalid", mapOf("command", commandLine));
        }
        throw new IllegalArgumentException("Unknown member action outcome " + outcome);
    }

    static String rootOf(String commandLine) {
        String firstToken = commandLine.trim().split("\\s+", 2)[0];
        String withoutSlash = firstToken.startsWith("/") ? firstToken.substring(1) : firstToken;
        return withoutSlash.toLowerCase(Locale.ROOT);
    }

    public static boolean answersElsewhere(CommandOrigin origin) {
        return origin.kind() == CommandOrigin.Kind.REMOTE_CONSOLE;
    }

    public interface Sender {
        CommandOrigin origin();

        void reply(String message);

        Consumer<String> answerRecipient();
    }
}
