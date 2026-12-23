package gg.modl.backend.voice.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;

public interface VoiceExemptionRepository {
    boolean isExempt(String minecraftUuid);

    Set<String> findExemptAmong(Collection<String> minecraftUuids);

    boolean setExempt(String minecraftUuid, boolean exempt, String actor, Instant at);
}
