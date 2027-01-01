package gg.modl.minecraft.features.mute;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.chat.CommandMatcher;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.mute.ChatMuteRoster;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.UUID;
import java.util.function.Function;

public final class MutedCommandGuard {
    private final ChatMuteRoster mutes;
    private final FeaturesLocaleManager localeManager;
    private final PanelUrl panelUrl;
    private final Function<String, Collection<String>> commandNames;

    public MutedCommandGuard(ChatMuteRoster mutes, FeaturesLocaleManager localeManager, PanelUrl panelUrl,
                             Function<String, Collection<String>> commandNames) {
        this.mutes = mutes;
        this.localeManager = localeManager;
        this.panelUrl = panelUrl;
        this.commandNames = commandNames;
    }

    public @Nullable ChatText refusal(UUID player, String commandLine) {
        SimplePunishment mute = mutes.muteOf(player);
        if (mute == null || !CommandMatcher.of(mutes.mutedCommands(), commandNames).matches(commandLine)) return null;
        return new PunishmentMessageService(localeManager.shared(), panelUrl)
                .getMuteMessage(panelUrl.known().isPresent() ? mute : null);
    }
}
