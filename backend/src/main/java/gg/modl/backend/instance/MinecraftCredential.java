package gg.modl.backend.instance;

import gg.modl.backend.serverkey.ServerKey;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.proto.modl.v1.ServerRole;
import org.jspecify.annotations.Nullable;

public record MinecraftCredential(ServerKeyScope scope, @Nullable String keyId, @Nullable String keyName, Source source) {
    private static final MinecraftCredential INSTANCE_KEY =
        new MinecraftCredential(ServerKeyScope.FULL, null, null, Source.INSTANCE_KEY);
    private static final MinecraftCredential INTERNAL_KEY =
        new MinecraftCredential(ServerKeyScope.FULL, null, null, Source.INTERNAL_KEY);

    public static MinecraftCredential instanceKey() {
        return INSTANCE_KEY;
    }

    public static MinecraftCredential internalKey() {
        return INTERNAL_KEY;
    }

    public static MinecraftCredential of(ServerKey key) {
        return serverKey(key.scope(), key.id(), key.name());
    }

    public static MinecraftCredential serverKey(ServerKeyScope scope, String id, String name) {
        return new MinecraftCredential(scope, id, name, Source.SERVER_KEY);
    }

    public boolean isMemberOnly() {
        return scope.isMemberOnly();
    }

    public ServerRole roleClaimedAs(ServerRole claimed) {
        return isMemberOnly() ? ServerRole.SERVER_ROLE_MEMBER : claimed;
    }

    public @Nullable String serverName(@Nullable String claimedName) {
        return keyName != null ? keyName : claimedName;
    }

    public String keyIdentity() {
        return source == Source.SERVER_KEY ? "key:" + keyId : source.name();
    }

    public boolean isSameKeyAs(MinecraftCredential other) {
        return keyIdentity().equals(other.keyIdentity());
    }

    public boolean isPanelHost() {
        return source == Source.INTERNAL_KEY;
    }

    public enum Source {
        INSTANCE_KEY,
        INTERNAL_KEY,
        SERVER_KEY
    }
}
