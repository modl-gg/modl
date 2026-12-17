package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.commands.CommandSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.MinecartCommandBlock;
import net.minecraft.world.level.BaseCommandBlock;

public final class CommandBlockSources {
    private CommandBlockSources() {
    }

    public static boolean isCommandBlock(CommandSource source) {
        return CommandBlockSourceType.matches(source);
    }

    public static boolean isCommandBlockMinecart(Entity entity) {
        return entity instanceof MinecartCommandBlock;
    }

    private abstract static class CommandBlockSourceType extends BaseCommandBlock {
        private static boolean matches(CommandSource source) {
            return source instanceof CloseableCommandBlockSource;
        }
    }
}
