package gg.modl.backend.storage;

public final class StorageNamespace {
    public static final String NAME = "modl_instance";
    public static final String KEY_PREFIX = NAME + "/";
    public static final String CONNECTION_PROBE_PREFIX = KEY_PREFIX + ".modl-connection-test/";

    private StorageNamespace() {
    }
}
