package gg.modl.minecraft.features.voice.live;

import gg.modl.minecraft.api.http.VoiceApi;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.request.DisruptiveMicrophone;
import gg.modl.minecraft.api.http.request.VoiceSegmentData;
import gg.modl.minecraft.api.http.response.VoiceExemptionStatus;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class RecordingVoiceApi implements VoiceApi {
    final List<VoiceSegmentData> segments = new ArrayList<>();
    final List<CompletableFuture<Void>> answers = new ArrayList<>();
    final List<List<DisruptiveMicrophone>> microphones = new ArrayList<>();

    @Override
    public CompletableFuture<VoiceExemptionStatus> voiceExemptions(Collection<UUID> players) {
        throw new UnsupportedOperationException();
    }

    @Override
    public CompletableFuture<Void> authorizeVoiceCapture(String minecraftUuid, String reason, @Nullable String ticketId,
                                                         ActionIssuer issuer) {
        throw new UnsupportedOperationException();
    }

    @Override
    public CompletableFuture<Void> uploadVoiceSegment(VoiceSegmentData segment) {
        segments.add(segment);
        CompletableFuture<Void> answer = new CompletableFuture<>();
        answers.add(answer);
        return answer;
    }

    @Override
    public CompletableFuture<Void> reportDisruptiveMicrophones(List<DisruptiveMicrophone> batch) {
        microphones.add(batch);
        return CompletableFuture.completedFuture(null);
    }
}
