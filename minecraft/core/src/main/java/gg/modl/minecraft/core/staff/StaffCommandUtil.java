package gg.modl.minecraft.core.staff;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.CommandUtil;
import revxrsal.commands.command.CommandActor;

import java.util.UUID;

public final class StaffCommandUtil {
    private StaffCommandUtil() {}

    public static StaffDisplay resolveActorDisplay(CommandActor actor, Platform platform, Cache cache,
                                                   ChatText consoleFallback, ChatText staffFallback,
                                                   boolean useUsername) {
        if (CommandUtil.isConsole(actor)) return consoleDisplay(consoleFallback);
        return resolvePlayerDisplay(actor.uniqueId(), platform, cache, staffFallback, useUsername);
    }

    public static StaffDisplay consoleDisplay(ChatText consoleName) {
        return new StaffDisplay(consoleName, consoleName);
    }

    public static StaffDisplay resolvePlayerDisplay(UUID uuid, Platform platform, Cache cache,
                                                    ChatText staffFallback) {
        return resolvePlayerDisplay(uuid, platform, cache, staffFallback, false);
    }

    public static StaffDisplay resolvePlayerDisplay(UUID uuid, Platform platform, Cache cache,
                                                    ChatText staffFallback, boolean useUsername) {
        AbstractPlayer player = platform.getPlayer(uuid);
        Object inGameName = player != null ? playerName(player, useUsername) : staffFallback;
        String panelName = cache != null ? cache.getStaffDisplayName(uuid) : null;
        return new StaffDisplay(inGameName, panelName != null ? panelName : inGameName);
    }

    private static String playerName(AbstractPlayer player, boolean useUsername) {
        return useUsername ? player.getUsername() : player.getName();
    }

    public static final class StaffDisplay {
        private final Object inGameName;
        private final Object panelName;

        private StaffDisplay(Object inGameName, Object panelName) {
            this.inGameName = inGameName;
            this.panelName = panelName;
        }

        public Object getInGameName() {
            return inGameName;
        }

        public Object getPanelName() {
            return panelName;
        }
    }
}
