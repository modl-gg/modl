package gg.modl.minecraft.core.chat;

import gg.modl.minecraft.core.command.ConfiguredCommandAliases;
import gg.modl.redaction.CredentialCommandRedactor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;

public final class ConfiguredRedaction {
    private static final String LINK_SUBCOMMAND = " link";

    private ConfiguredRedaction() {
    }

    public static CredentialCommandRedactor redactor(ConfiguredCommandAliases aliases,
                                                     Collection<String> configuredCommands,
                                                     Function<String, Collection<String>> platformNames) {
        List<String> commands = new ArrayList<>(configuredCommands);
        for (String alias : aliases.aliasesFor("modl")) commands.add(alias + LINK_SUBCOMMAND);
        commands.addAll(aliases.aliasesFor("tclaim"));
        return new CredentialCommandRedactor(commands, platformNames);
    }
}
