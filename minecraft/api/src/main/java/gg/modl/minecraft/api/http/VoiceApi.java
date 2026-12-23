package gg.modl.minecraft.api.http;

import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.response.VoiceExemptionStatus;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface VoiceApi {
    int MAX_EXEMPTION_QUERY = 512;

    CompletableFuture<VoiceExemptionStatus> voiceExemptions(Collection<UUID> players);

    CompletableFuture<Void> authorizeVoiceCapture(String minecraftUuid, String reason, @Nullable String ticketId,
                                                  ActionIssuer issuer);
}
