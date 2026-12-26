package gg.modl.minecraft.api.http;

import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface ReportApi {
    int MAX_REPORTS = 100;

    CompletableFuture<ReportsResponse> getReports(String status, @Nullable String type, int limit);

    CompletableFuture<ReportsResponse> getPlayerReports(UUID playerUuid, String status, @Nullable String type, int limit);

    CompletableFuture<Void> dismissReport(String reportId, String dismissedBy, String reason, ActionIssuer issuer);
}
