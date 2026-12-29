package gg.modl.backend.update.compat;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.instance.ServerLimits;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.version.VersionCompatibility;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RefusedServers {
    static final int CAPACITY = ServerLimits.MAX_REMEMBERED_SERVERS;
    static final Duration EXPIRY = Duration.ofMinutes(10);
    static final Duration CALLING_WINDOW = Duration.ofSeconds(90);

    private final Clock clock;
    private final Map<String, RefusedServer> refused = new LinkedHashMap<>();

    public void refused(PluginCaller caller, VersionCompatibility compatibility) {
        String bootId = caller.identity().bootId();
        if (bootId == null) {
            return;
        }
        Instant now = clock.instant();
        keep(slotOf(caller.credential(), bootId), new RefusedServer(bootId, caller.identity().platform(),
            caller.identity().pluginVersion(), compatibility, now, now, caller.role(), caller.credential(), caller.update()));
    }

    private synchronized void keep(String slot, RefusedServer server) {
        removeExpired(server.refusedAt());
        RefusedServer earlier = refused.remove(slot);
        if (refused.size() >= CAPACITY) {
            makeRoom();
        }
        refused.put(slot, earlier != null && earlier.bootId().equals(server.bootId()) ? server.continuing(earlier) : server);
    }

    private void makeRoom() {
        refused.entrySet().stream()
            .min(Comparator.comparing(server -> server.getValue().role() == ServerRole.SERVER_ROLE_CORE))
            .map(Map.Entry::getKey)
            .ifPresent(refused::remove);
    }

    public synchronized void accepted(PluginCaller caller) {
        String bootId = caller.identity().bootId();
        if (bootId != null && !refused.isEmpty()) {
            refused.remove(slotOf(caller.credential(), bootId));
        }
    }

    public synchronized List<RefusedServer> current() {
        removeExpired(clock.instant());
        return List.copyOf(refused.values());
    }

    public boolean stillCalls(RefusedServer server) {
        return !server.refusedAt().isBefore(clock.instant().minus(CALLING_WINDOW));
    }

    private static String slotOf(MinecraftCredential credential, String bootId) {
        return credential.isMemberOnly() ? credential.keyIdentity() : credential.keyIdentity() + "|" + bootId;
    }

    private void removeExpired(Instant now) {
        Instant oldestAllowed = now.minus(EXPIRY);
        refused.values().removeIf(server -> server.refusedAt().isBefore(oldestAllowed));
    }

    public record RefusedServer(String bootId, String platform, String pluginVersion, VersionCompatibility compatibility,
                                Instant refusedAt, Instant firstRefusedAt, ServerRole role, MinecraftCredential credential,
                                @Nullable PluginUpdateReport update) {
        public @Nullable String keyName() {
            return credential.keyName();
        }

        RefusedServer continuing(RefusedServer earlier) {
            return new RefusedServer(bootId, platform, pluginVersion, compatibility, refusedAt, earlier.firstRefusedAt,
                role == ServerRole.SERVER_ROLE_UNSPECIFIED ? earlier.role : role, credential, update != null ? update : earlier.update);
        }
    }
}
