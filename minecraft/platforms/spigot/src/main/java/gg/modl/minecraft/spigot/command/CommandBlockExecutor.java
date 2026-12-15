package gg.modl.minecraft.spigot.command;

import org.bukkit.entity.Entity;
import org.jspecify.annotations.Nullable;

public final class CommandBlockExecutor {
    static final CommandBlockExecutor NONE = new CommandBlockExecutor(true, null);
    static final CommandBlockExecutor UNREADABLE = new CommandBlockExecutor(false, null);

    private final boolean known;
    private final @Nullable Entity entity;

    private CommandBlockExecutor(boolean known, @Nullable Entity entity) {
        this.known = known;
        this.entity = entity;
    }

    static CommandBlockExecutor of(Entity entity) {
        return new CommandBlockExecutor(true, entity);
    }

    boolean known() {
        return known;
    }

    @Nullable Entity entity() {
        return entity;
    }
}
