package gg.modl.minecraft.api.http.response;

import lombok.Value;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Value
public class VoiceExemptionStatus {
    Set<UUID> exempt;
    Set<UUID> unplaced;

    public VoiceExemptionStatus(Set<UUID> exempt, Set<UUID> unplaced) {
        this.exempt = Collections.unmodifiableSet(new HashSet<>(exempt));
        this.unplaced = Collections.unmodifiableSet(new HashSet<>(unplaced));
    }

    public boolean answered(UUID player) {
        return !unplaced.contains(player);
    }

    public boolean isExempt(UUID player) {
        return exempt.contains(player);
    }
}
