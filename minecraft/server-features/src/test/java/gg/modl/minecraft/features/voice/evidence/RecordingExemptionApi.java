package gg.modl.minecraft.features.voice.evidence;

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
import java.util.function.Function;

final class RecordingExemptionApi implements VoiceApi {
    private final List<Collection<UUID>> queries;
    private final Function<Collection<UUID>, CompletableFuture<VoiceExemptionStatus>> answer;

    RecordingExemptionApi(List<Collection<UUID>> queries,
                          Function<Collection<UUID>, CompletableFuture<VoiceExemptionStatus>> answer) {
        this.queries = queries;
        this.answer = answer;
    }

    @Override
    public CompletableFuture<VoiceExemptionStatus> voiceExemptions(Collection<UUID> players) {
        queries.add(new ArrayList<>(players));
        return answer.apply(players);
    }

    @Override
    public CompletableFuture<Void> authorizeVoiceCapture(String minecraftUuid, String reason, @Nullable String ticketId,
                                                         ActionIssuer issuer) {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> uploadVoiceSegment(VoiceSegmentData segment) {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> reportDisruptiveMicrophones(List<DisruptiveMicrophone> microphones) {
        return CompletableFuture.completedFuture(null);
    }
}
