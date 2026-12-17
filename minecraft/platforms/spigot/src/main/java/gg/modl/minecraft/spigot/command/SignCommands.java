package gg.modl.minecraft.spigot.command;

import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.core.util.PluginLogger;
import org.bukkit.event.Event;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

import java.util.Set;

public final class SignCommands {
    public static final String UNRECOGNIZED_NOTICE = "modl cannot recognize sign commands on this server, so players can run "
            + "modl commands only by typing them until modl is updated.";
    static final String PAPER_SIGN_EVENT = "io.papermc.paper.event.player.PlayerSignCommandPreprocessEvent";

    private final @Nullable EventMarks signEvents;
    private final @Nullable EventMarks typedCommands;

    private SignCommands(@Nullable EventMarks signEvents, @Nullable EventMarks typedCommands) {
        this.signEvents = signEvents;
        this.typedCommands = typedCommands;
    }

    public static SignCommands byFrames() {
        return new SignCommands(null, null);
    }

    static SignCommands marking(EventMarks signEvents) {
        return new SignCommands(signEvents, null);
    }

    static SignCommands typedOnly(EventMarks typedCommands) {
        return new SignCommands(null, typedCommands);
    }

    public static SignCommands detect(Plugin plugin, Set<DispatchFrames.Role> unrecognizedFrames, PluginLogger logger) {
        @Nullable Class<? extends Event> signEvent = eventType(PAPER_SIGN_EVENT, plugin.getServer().getClass().getClassLoader());
        if (signEvent != null) return marking(EventMarks.register(plugin, signEvent, signEvent::isInstance));
        if (!unrecognizedFrames.contains(DispatchFrames.Role.SIGN) && !unrecognizedFrames.contains(DispatchFrames.Role.COMMAND_DISPATCHER)) {
            return byFrames();
        }
        logger.warning(UNRECOGNIZED_NOTICE);
        return typedOnly(EventMarks.register(plugin, PlayerCommandPreprocessEvent.class,
                event -> event.getClass() == PlayerCommandPreprocessEvent.class));
    }

    boolean refuses(DispatchFrames.Dispatch dispatch, CommandOrigin origin) {
        if (dispatch.startedBySign() || enclosedBy(signEvents, dispatch)) return true;
        return typedCommands != null && origin.issuer().kind() == CommandOrigin.Kind.PLAYER && !typedCommands.enclose(dispatch);
    }

    private static boolean enclosedBy(@Nullable EventMarks events, DispatchFrames.Dispatch dispatch) {
        return events != null && events.enclose(dispatch);
    }

    private static @Nullable Class<? extends Event> eventType(String name, ClassLoader serverClasses) {
        try {
            return Class.forName(name, false, serverClasses).asSubclass(Event.class);
        } catch (ClassNotFoundException | LinkageError | ClassCastException missing) {
            return null;
        }
    }
}
