package gg.modl.minecraft.api.http;

import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.DisruptiveMicrophone;
import gg.modl.minecraft.api.http.request.VoiceSegmentData;
import gg.modl.minecraft.api.http.response.VoiceExemptionStatus;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface VoiceApi {
    CompletableFuture<VoiceExemptionStatus> voiceExemptions(Collection<UUID> players);

    CompletableFuture<Void> authorizeVoiceCapture(String minecraftUuid, String reason, @Nullable String ticketId,
                                                  ActionIssuer issuer);

    CompletableFuture<Void> uploadVoiceSegment(VoiceSegmentData segment);

    CompletableFuture<Void> reportDisruptiveMicrophones(List<DisruptiveMicrophone> microphones);
}
