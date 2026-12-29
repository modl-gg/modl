package gg.modl.minecraft.modded;

import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

public final class MixinTargets {
    private static final Set<String> RECORDED = ConcurrentHashMap.newKeySet();

    private MixinTargets() {
    }

    public static void record(Collection<String> targets) {
        targets.forEach(target -> RECORDED.add(target.replace('/', '.')));
    }

    public static void loadAll(ClassLoader loader) {
        load(RECORDED, loader);
    }

    static void load(Collection<String> targets, ClassLoader loader) {
        if (targets.isEmpty()) throw new IllegalStateException("modl's mixins name no target classes, so modl cannot check that they apply");
        for (String target : new TreeSet<>(targets)) {
            try {
                Class.forName(target, false, loader);
            } catch (ClassNotFoundException missing) {
                throw new IllegalStateException("modl cannot load " + target + ", a class its mixins change", missing);
            }
        }
    }
}
