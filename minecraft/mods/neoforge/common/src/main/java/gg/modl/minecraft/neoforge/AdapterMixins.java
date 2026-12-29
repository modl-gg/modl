package gg.modl.minecraft.neoforge;

import gg.modl.minecraft.modded.MixinTargets;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class AdapterMixins implements IMixinConfigPlugin {
    private static final String ADAPTER_PACKAGE_PREFIX = AdapterMixins.class.getPackage().getName() + ".";

    private String adapterId = "";
    private String mixinPackage = "";
    private boolean current;

    @Override
    public void onLoad(String mixinPackage) {
        this.mixinPackage = mixinPackage;
        String relative = mixinPackage.substring(ADAPTER_PACKAGE_PREFIX.length());
        adapterId = relative.substring(0, relative.indexOf('.'));
        current = adapterId.equals(NeoForgeAdapters.adapterId(MinecraftRelease.version()));
    }

    @Override
    public @Nullable String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return current;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        if (!current) return Collections.emptyList();
        String list = NeoForgeAdapters.mixinList(adapterId);
        try (InputStream in = AdapterMixins.class.getResourceAsStream(list)) {
            if (in == null) throw new IllegalStateException("modl's NeoForge mod lacks its mixin list " + list);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                List<String> mixins = reader.lines().filter(line -> !line.isEmpty()).collect(Collectors.toList());
                MixinTargets.record(DeclaredMixinTargets.of(mixinPackage, mixins));
                return mixins;
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
