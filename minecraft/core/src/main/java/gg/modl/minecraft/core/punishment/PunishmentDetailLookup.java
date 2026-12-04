package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.PunishmentIds;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PunishmentApi;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse.PunishmentDetail;
import gg.modl.minecraft.core.util.Throwables;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public final class PunishmentDetailLookup {
    public static final String LOAD_FAILED_KEY = "print.punishment_detail.load_failed";

    private PunishmentDetailLookup() {
    }

    public static CompletableFuture<Optional<PunishmentDetail>> find(PunishmentApi punishments, String punishmentId) {
        if (!PunishmentIds.isWellFormed(punishmentId)) return CompletableFuture.completedFuture(Optional.empty());
        return punishments.getPunishmentDetail(punishmentId).handle(PunishmentDetailLookup::answer);
    }

    private static Optional<PunishmentDetail> answer(@Nullable PunishmentDetailResponse response,
                                                     @Nullable Throwable failure) {
        if (failure == null) {
            return response != null && response.isSuccess() ? Optional.ofNullable(response.getPunishment()) : Optional.empty();
        }
        Throwable cause = Throwables.rootCause(failure);
        if (cause instanceof ApiClientException && ((ApiClientException) cause).isNotFound()) return Optional.empty();
        throw new CompletionException(cause);
    }
}
