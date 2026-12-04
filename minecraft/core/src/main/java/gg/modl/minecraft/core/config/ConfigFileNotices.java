package gg.modl.minecraft.core.config;

final class ConfigFileNotices {
    private ConfigFileNotices() {
    }

    static String usingDefaults(UnreadableConfigFile unreadable) {
        return "[config] Failed to load " + unreadable.getFileName() + ": " + unreadable.getProblem()
                + ". The defaults are used until it is fixed.";
    }

    static String keepingPrevious(UnreadableConfigFile unreadable) {
        return "[config] Failed to reload " + unreadable.getFileName() + ": " + unreadable.getProblem()
                + ". The previous settings stay active until it is fixed.";
    }
}
