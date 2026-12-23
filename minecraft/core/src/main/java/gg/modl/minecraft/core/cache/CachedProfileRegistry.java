package gg.modl.minecraft.core.cache;

import gg.modl.minecraft.core.mute.MuteLedgers;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CachedProfileRegistry {
    private final Map<UUID, CachedProfile> profiles = new ConcurrentHashMap<>();
    private final MuteLedgers muteLedgers;

    public CachedProfileRegistry() {
        this(MuteLedgers.unscheduled());
    }

    public CachedProfileRegistry(MuteLedgers muteLedgers) {
        this.muteLedgers = muteLedgers;
    }

    public CachedProfile createProfile(UUID uuid, PlayerConnection connection) {
        CachedProfile profile = new CachedProfile(uuid, connection, muteLedgers.create(uuid));
        CachedProfile replaced = profiles.put(uuid, profile);
        if (replaced != null) replaced.mutes().close();
        return profile;
    }

    public @Nullable CachedProfile getProfile(UUID uuid) {
        return profiles.get(uuid);
    }

    public @Nullable CachedProfile ownedProfile(UUID uuid, PlayerConnection connection) {
        CachedProfile profile = profiles.get(uuid);
        return profile != null && profile.belongsTo(connection) ? profile : null;
    }

    public void destroyProfile(UUID uuid, PlayerConnection connection) {
        CachedProfile profile = profiles.get(uuid);
        if (profile != null && profile.belongsTo(connection) && profiles.remove(uuid, profile)) profile.mutes().close();
    }

    public boolean hasProfile(UUID uuid) {
        return profiles.containsKey(uuid);
    }

    public Set<UUID> getOnlinePlayers() {
        return Collections.unmodifiableSet(profiles.keySet());
    }

    public Collection<CachedProfile> getAllProfiles() {
        return Collections.unmodifiableCollection(profiles.values());
    }

    public Set<UUID> getInterceptors() {
        Set<UUID> result = new HashSet<>();
        for (CachedProfile profile : profiles.values()) {
            if (profile.isInterceptingNetworkChat()) result.add(profile.getUuid());
        }
        return Collections.unmodifiableSet(result);
    }
}
