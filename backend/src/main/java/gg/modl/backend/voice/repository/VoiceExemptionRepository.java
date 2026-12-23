package gg.modl.backend.voice.repository;

import java.time.Instant;

public interface VoiceExemptionRepository {
    boolean isExempt(String minecraftUuid);

    boolean setExempt(String minecraftUuid, boolean exempt, String actor, Instant at);
}
