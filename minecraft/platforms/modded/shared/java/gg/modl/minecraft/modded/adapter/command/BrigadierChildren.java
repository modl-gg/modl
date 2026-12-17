package gg.modl.minecraft.modded.adapter.command;

import com.mojang.brigadier.tree.CommandNode;

import java.lang.reflect.Field;
import java.util.Map;

final class BrigadierChildren {
    private static final String[] CHILD_MAPS = {"children", "literals", "arguments"};

    private BrigadierChildren() {
    }

    static boolean remove(CommandNode<?> parent, String name) {
        if (parent.getChild(name) == null) return true;
        try {
            for (String mapName : CHILD_MAPS) childMap(parent, mapName).remove(name);
            return parent.getChild(name) == null;
        } catch (ReflectiveOperationException | RuntimeException unreachable) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, ?> childMap(CommandNode<?> node, String name) throws ReflectiveOperationException {
        Field field = CommandNode.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<String, ?>) field.get(node);
    }
}
