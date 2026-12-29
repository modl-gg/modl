package gg.modl.update.version;

public final class CompatibilityHeaders {
    public static final String PLUGIN_VERSION = "X-Modl-Plugin-Version";
    public static final String BOOT_ID = "X-Modl-Boot-Id";
    public static final String PLATFORM = "X-Modl-Platform";
    public static final String SERVER_ROLE = "X-Modl-Server-Role";
    public static final String COMPATIBILITY = "X-Modl-Compatibility";
    public static final String SERVER_VERSION = "X-Modl-Server-Version";
    public static final String PLUGIN_TARGET = "X-Modl-Plugin-Target";
    public static final String PLUGIN_UPDATE = "X-Modl-Plugin-Update";
    public static final String VERSION_MISMATCH_CODE = "VERSION_MISMATCH";
    public static final int REFUSAL_STATUS = 409;
    public static final String PLUGIN_VERSION_REQUIRED_CODE = "PLUGIN_VERSION_REQUIRED";
    public static final int REQUIRED_STATUS = 400;
    public static final int VERSION_MISMATCH_CLOSE_CODE = 4014;
    public static final int MAX_BOOT_ID_LENGTH = 36;
    public static final int MAX_PLATFORM_LENGTH = 16;
    public static final int MAX_PLUGIN_TARGET_LENGTH = 256;
    public static final int MAX_PLUGIN_UPDATE_LENGTH = 512;

    private CompatibilityHeaders() {
    }
}
