package gg.modl.minecraft.spigot.features.reporter.hook;

import gg.modl.minecraft.features.reporter.hook.AnticheatAttachment;
import gg.modl.minecraft.features.reporter.hook.AnticheatFlagSink;
import gg.modl.minecraft.features.reporter.hook.AnticheatIntegration;
import org.bukkit.Bukkit;
import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.Function;

public final class PluginAnticheat implements AnticheatIntegration {
    private final String name;
    private final BooleanSupplier installed;
    private final Function<AnticheatFlagSink, @Nullable AnticheatAttachment> attacher;

    private PluginAnticheat(String name, BooleanSupplier installed,
                            Function<AnticheatFlagSink, @Nullable AnticheatAttachment> attacher) {
        this.name = name;
        this.installed = installed;
        this.attacher = attacher;
    }

    public static PluginAnticheat enabledPlugin(String pluginName,
                                                Function<AnticheatFlagSink, @Nullable AnticheatAttachment> attacher) {
        return new PluginAnticheat(pluginName, () -> Bukkit.getPluginManager().isPluginEnabled(pluginName), attacher);
    }

    public static PluginAnticheat when(String name, BooleanSupplier installed,
                                       Function<AnticheatFlagSink, @Nullable AnticheatAttachment> attacher) {
        return new PluginAnticheat(name, installed, attacher);
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public boolean installed() {
        return installed.getAsBoolean();
    }

    @Override
    public @Nullable AnticheatAttachment attach(AnticheatFlagSink sink) {
        return attacher.apply(sink);
    }
}
