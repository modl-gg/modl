package gg.modl.minecraft.features.freeze;

import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import lombok.RequiredArgsConstructor;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RequiredArgsConstructor
public class FreezeCore implements FrozenPlayers {
    private final FeaturesLocaleManager localeManager;
    private final FreezeOps ops;
    private final Set<UUID> frozen = ConcurrentHashMap.newKeySet();

    public void freeze(UUID target) {
        if (!frozen.add(target)) return;
        ops.onFrozen(target);
        ops.sendMessage(target, localeManager.text("freeze.frozen"));
    }

    public void unfreeze(UUID target) {
        if (!frozen.remove(target)) return;
        ops.onUnfrozen(target);
        ops.sendMessage(target, localeManager.text("freeze.unfrozen"));
    }

    public void releaseLocal(UUID target) {
        if (!frozen.remove(target)) return;
        ops.onUnfrozen(target);
    }

    @Override
    public boolean isFrozen(UUID uuid) {
        return frozen.contains(uuid);
    }

    @Override
    public Set<UUID> frozenPlayers() {
        return Collections.unmodifiableSet(new HashSet<>(frozen));
    }
}
