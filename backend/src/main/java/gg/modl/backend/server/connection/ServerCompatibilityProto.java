package gg.modl.backend.server.connection;

import gg.modl.proto.modl.v1.ServerCompatibility;
import gg.modl.update.version.VersionCompatibility;

public final class ServerCompatibilityProto {
    private ServerCompatibilityProto() {
    }

    public static ServerCompatibility of(VersionCompatibility compatibility) {
        return switch (compatibility) {
            case COMPATIBLE -> ServerCompatibility.SERVER_COMPATIBILITY_COMPATIBLE;
            case PLUGIN_OLDER -> ServerCompatibility.SERVER_COMPATIBILITY_PLUGIN_OLDER;
            case SERVER_OLDER -> ServerCompatibility.SERVER_COMPATIBILITY_SERVER_OLDER;
            case UNKNOWN -> ServerCompatibility.SERVER_COMPATIBILITY_UNKNOWN;
        };
    }
}
