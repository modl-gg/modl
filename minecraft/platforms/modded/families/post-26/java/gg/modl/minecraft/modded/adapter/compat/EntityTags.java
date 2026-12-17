package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.world.entity.Entity;

import java.util.Set;

public final class EntityTags {
    private EntityTags() {
    }

    public static Set<String> of(Entity entity) {
        return entity.entityTags();
    }
}
