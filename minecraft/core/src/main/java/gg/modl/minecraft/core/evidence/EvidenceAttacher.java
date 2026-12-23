package gg.modl.minecraft.core.evidence;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface EvidenceAttacher {
    CompletableFuture<Void> attachVoiceClips(String ticketId, List<String> clipIds);
}
