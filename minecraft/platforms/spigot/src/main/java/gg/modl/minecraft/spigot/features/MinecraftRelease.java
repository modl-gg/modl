package gg.modl.minecraft.spigot.features;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MinecraftRelease {
    private static final Pattern RELEASE_VERSION = Pattern.compile("^\\d+(?:\\.\\d+)*");

    private MinecraftRelease() {
    }

    public static String of(String bukkitVersion) {
        Matcher matcher = RELEASE_VERSION.matcher(bukkitVersion);
        return matcher.find() ? matcher.group() : bukkitVersion;
    }
}
