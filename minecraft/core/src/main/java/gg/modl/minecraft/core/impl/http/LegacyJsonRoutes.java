package gg.modl.minecraft.core.impl.http;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import gg.modl.minecraft.api.http.request.EndImportJobRequest;
import gg.modl.minecraft.api.http.request.ExportProgressRequest;
import gg.modl.minecraft.api.http.request.PanelAccountLinkRequest;
import gg.modl.minecraft.api.http.request.PanelLoginLinkRequest;
import gg.modl.minecraft.api.http.request.StartImportJobRequest;
import gg.modl.minecraft.api.http.response.ChatLogsResponse;
import gg.modl.minecraft.api.http.response.CommandLogsResponse;
import gg.modl.minecraft.api.http.response.ImportJobResponse;
import gg.modl.minecraft.api.http.response.ImportStatusResponse;
import gg.modl.minecraft.api.http.response.PanelAccountLinkResponse;
import gg.modl.minecraft.api.http.response.PanelLoginLinkResponse;
import gg.modl.minecraft.api.http.response.PlayerStandingResponse;
import gg.modl.minecraft.api.http.response.Staff2faTokenResponse;
import gg.modl.minecraft.core.connection.BackendConnections;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class LegacyJsonRoutes extends AbstractModlHttpTransport {
    static final String BASE_PATH = "/v1";
    private static final String IMPORT_JOBS_PATH = "/minecraft/migration/jobs";
    private static final String CONTENT_TYPE_JSON = "application/json";
    private static final int MAX_LOG_BODY_LENGTH = 1000;
    private static final String OPERATION_STAFF_2FA_TOKEN = "STAFF_2FA_TOKEN",
            OPERATION_PANEL_ACCOUNT_LINK = "PANEL_ACCOUNT_LINK", OPERATION_PANEL_LOGIN_LINK = "PANEL_LOGIN_LINK",
            OPERATION_COMMAND_LOGS = "COMMAND_LOGS";
    private static final Set<String> CREDENTIAL_OPERATIONS = new HashSet<>(Arrays.asList(
            OPERATION_STAFF_2FA_TOKEN, OPERATION_PANEL_ACCOUNT_LINK, OPERATION_PANEL_LOGIN_LINK, OPERATION_COMMAND_LOGS));

    private final Gson gson = new Gson();

    LegacyJsonRoutes(BackendConnections connections, boolean debugMode) {
        super(connections, BASE_PATH, debugMode, "V1", "modl-http-v1-", System::nanoTime);
    }

    static String importJobFilePath(String jobId) {
        return BASE_PATH + importJobPath(jobId) + "/file";
    }

    private static String importJobPath(String jobId) {
        return IMPORT_JOBS_PATH + "/" + RequestPaths.segment(jobId);
    }

    CompletableFuture<PlayerStandingResponse> getPlayerStanding(UUID uuid) {
        return get("/minecraft/players/" + uuid + "/standing", PlayerStandingResponse.class, null);
    }

    CompletableFuture<ImportJobResponse> startImport(StartImportJobRequest request) {
        return post(IMPORT_JOBS_PATH, gson.toJson(request), ImportJobResponse.class, null);
    }

    CompletableFuture<ImportStatusResponse> getImportStatus() {
        return get(IMPORT_JOBS_PATH + "/latest", ImportStatusResponse.class, null);
    }

    CompletableFuture<ImportJobResponse> getImportJob(String jobId) {
        return get(importJobPath(jobId), ImportJobResponse.class, null);
    }

    CompletableFuture<ImportJobResponse> reportExportProgress(String jobId, ExportProgressRequest request) {
        return post(importJobPath(jobId) + "/progress", gson.toJson(request), ImportJobResponse.class, null);
    }

    CompletableFuture<ImportJobResponse> endImport(String jobId, EndImportJobRequest request) {
        return post(importJobPath(jobId) + "/end", gson.toJson(request), ImportJobResponse.class, null);
    }

    CompletableFuture<Staff2faTokenResponse> generateStaff2faToken(String minecraftUuid, String ip) {
        JsonObject body = new JsonObject();
        body.addProperty("minecraftUuid", minecraftUuid);
        body.addProperty("ip", ip);
        return post("/minecraft/staff/2fa/generate", gson.toJson(body), Staff2faTokenResponse.class,
                OPERATION_STAFF_2FA_TOKEN);
    }

    CompletableFuture<PanelAccountLinkResponse> linkPanelAccount(PanelAccountLinkRequest request) {
        return post("/minecraft/panel/link-account", gson.toJson(request), PanelAccountLinkResponse.class,
                OPERATION_PANEL_ACCOUNT_LINK);
    }

    CompletableFuture<PanelLoginLinkResponse> createPanelLoginLink(PanelLoginLinkRequest request) {
        return post("/minecraft/panel/login-link", gson.toJson(request), PanelLoginLinkResponse.class,
                OPERATION_PANEL_LOGIN_LINK);
    }

    CompletableFuture<ChatLogsResponse> getChatLogs(String playerUuid, int limit) {
        return get("/minecraft/players/" + RequestPaths.segment(playerUuid) + "/chat-logs?limit=" + limit,
                ChatLogsResponse.class, null);
    }

    CompletableFuture<CommandLogsResponse> getCommandLogs(String playerUuid, int limit) {
        return get("/minecraft/players/" + RequestPaths.segment(playerUuid) + "/command-logs?limit=" + limit,
                CommandLogsResponse.class, OPERATION_COMMAND_LOGS);
    }

    private <T> CompletableFuture<T> get(String endpoint, Class<T> responseType, @Nullable String operation) {
        return send(newRequest(basePath + endpoint, HttpMethod.GET, null, null, Collections.<String, String>emptyMap()),
                responseType, operation);
    }

    private <T> CompletableFuture<T> post(String endpoint, String json, Class<T> responseType,
                                          @Nullable String operation) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(HEADER_CONTENT_TYPE, CONTENT_TYPE_JSON);
        return send(newRequest(basePath + endpoint, HttpMethod.POST, json.getBytes(StandardCharsets.UTF_8), null, headers),
                responseType, operation);
    }

    private <T> CompletableFuture<T> send(HttpRequest request, Class<T> responseType, @Nullable String operation) {
        return execute(request, operation, backgroundLane,
                (requestId, responseBody) -> decodeJson(requestId, responseBody, responseType));
    }

    private <T> T decodeJson(String requestId, byte[] responseBody, Class<T> responseType) {
        try {
            return gson.fromJson(new String(responseBody, StandardCharsets.UTF_8), responseType);
        } catch (RuntimeException e) {
            logger.severe(String.format("[V1-REQ-%s] Failed to parse response: %s", requestId, e.getMessage()));
            throw new RuntimeException("Failed to parse V1 response: " + e.getMessage(), e);
        }
    }

    @Override
    protected void logRequest(String requestId, HttpRequest request) {
        logger.info(String.format("[V1-REQ-%s] %s %s", requestId, request.method, request.url));
        if (request.body != null) logger.info(String.format("[V1-REQ-%s] Body present", requestId));
    }

    @Override
    protected void logResponse(String requestId, int statusCode, byte[] body, long durationMs,
                               @Nullable String operation) {
        logger.info(String.format("[V1-RES-%s] Status: %d (took %dms)", requestId, statusCode, durationMs));
        if (body.length == 0 || CREDENTIAL_OPERATIONS.contains(operation)) return;
        String responseBody = new String(body, StandardCharsets.UTF_8);
        if (responseBody.length() <= MAX_LOG_BODY_LENGTH) {
            logger.info(String.format("[V1-RES-%s] Body: %s", requestId, responseBody));
        } else {
            logger.info(String.format("[V1-RES-%s] Body: %s... (truncated, %d chars total)",
                    requestId, responseBody.substring(0, MAX_LOG_BODY_LENGTH), responseBody.length()));
        }
    }

    @Override
    protected FailureBody readFailure(int statusCode, byte[] body) {
        String responseBody = new String(body, StandardCharsets.UTF_8);
        String fallback = String.format("V1 request failed with status code %d", statusCode);
        JsonObject error = parseObject(responseBody);
        if (error == null) return new FailureBody(fallback, null);
        String message = text(error, "error");
        if (message.isEmpty()) message = text(error, "message");
        String details = text(error, "errors");
        if (!details.isEmpty()) message = message + " Details: " + details;
        String code = text(error, "code");
        return new FailureBody(message.isEmpty() ? fallback : message, code.isEmpty() ? null : code);
    }

    private @Nullable JsonObject parseObject(String responseBody) {
        try {
            return gson.fromJson(responseBody, JsonObject.class);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    private static String text(JsonObject object, String name) {
        return object.has(name) && object.get(name).isJsonPrimitive() ? object.get(name).getAsString() : "";
    }
}
