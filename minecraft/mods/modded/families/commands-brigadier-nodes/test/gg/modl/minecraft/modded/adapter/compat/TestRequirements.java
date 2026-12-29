package gg.modl.minecraft.modded.adapter.compat;

import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;

public final class TestRequirements {
    private TestRequirements() {
    }

    public static boolean admits(CommandNode<CommandSourceStack> node, CommandSourceStack source) {
        return node.canUse(source);
    }
}
