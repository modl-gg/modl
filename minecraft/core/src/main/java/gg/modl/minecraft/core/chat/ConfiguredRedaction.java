package gg.modl.minecraft.core.chat;

import gg.modl.redaction.CredentialCommandRedactor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class ConfiguredRedaction {
    private static final String LINK_SUBCOMMAND = " link";

    private ConfiguredRedaction() {
    }

    public static CredentialCommandRedactor redactor(Map<String, String> commandAliases,
                                                     Collection<String> configuredCommands,
                                                     Function<String, Collection<String>> platformNames) {
        List<String> commands = new ArrayList<>(configuredCommands);
        for (String alias : aliasesOf(commandAliases, "modl")) commands.add(alias + LINK_SUBCOMMAND);
        commands.addAll(aliasesOf(commandAliases, "tclaim"));
        return new CredentialCommandRedactor(commands, platformNames);
    }

    private static List<String> aliasesOf(Map<String, String> commandAliases, String command) {
        List<String> aliases = new ArrayList<>();
        String configured = commandAliases.get(command);
        if (configured == null) return aliases;
        for (String alias : configured.split("\\|")) {
            if (!alias.trim().isEmpty()) aliases.add(alias.trim());
        }
        return aliases;
    }
}
