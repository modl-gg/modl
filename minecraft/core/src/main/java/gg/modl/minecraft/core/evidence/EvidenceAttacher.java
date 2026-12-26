package gg.modl.minecraft.core.evidence;

import gg.modl.minecraft.api.MediaKind;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface EvidenceAttacher {
    CompletableFuture<Void> attach(String ticketId, MediaKind kind, List<String> mediaIds);
}
