package gg.modl.minecraft.core.replay;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import gg.modl.minecraft.core.media.MediaUploadGrant;
import gg.modl.minecraft.core.media.MediaUploadKind;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ReplayUploadKind implements MediaUploadKind<ReplayUploadRequest> {
    public static final ReplayUploadKind INSTANCE = new ReplayUploadKind();
    private static final String INIT_PATH = "/v1/minecraft/replays/upload";
    private static final String CONFIRM_PATH = "/v1/minecraft/replays/confirm/";

    private final Gson gson = new Gson();

    private ReplayUploadKind() {
    }

    @Override
    public String label() {
        return "replay";
    }

    @Override
    public String initPath() {
        return INIT_PATH;
    }

    @Override
    public String confirmPath(String mediaId) {
        return CONFIRM_PATH + mediaId;
    }

    @Override
    public String contentType() {
        return "application/json";
    }

    @Override
    public byte[] encode(ReplayUploadRequest request) {
        JsonObject body = new JsonObject();
        body.addProperty("mcVersion", request.getMcVersion());
        body.addProperty("fileSize", request.getFileSize());
        if (request.getTargetUuid() != null) body.addProperty("targetUuid", request.getTargetUuid().toString());
        if (request.getTargetName() != null && !request.getTargetName().isEmpty()) {
            body.addProperty("targetName", request.getTargetName());
        }
        return gson.toJson(body).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public MediaUploadGrant parseGrant(byte[] body) throws IOException {
        String text = new String(body, StandardCharsets.UTF_8);
        JsonObject json;
        try {
            json = gson.fromJson(text, JsonObject.class);
        } catch (JsonSyntaxException malformed) {
            throw new IOException("Malformed init response: " + text, malformed);
        }
        if (json == null || !isString(json, "replayId") || !isString(json, "uploadUrl")) {
            throw new IOException("Malformed init response: " + text);
        }
        Map<String, String> requiredHeaders = new LinkedHashMap<>();
        if (json.has("requiredHeaders") && json.get("requiredHeaders").isJsonObject()) {
            for (Map.Entry<String, JsonElement> header : json.getAsJsonObject("requiredHeaders").entrySet()) {
                if (header.getValue() != null && header.getValue().isJsonPrimitive()) {
                    requiredHeaders.put(header.getKey(), header.getValue().getAsString());
                }
            }
        }
        return new MediaUploadGrant(json.get("replayId").getAsString(), json.get("uploadUrl").getAsString(),
                isString(json, "method") ? json.get("method").getAsString() : null, requiredHeaders);
    }

    private static boolean isString(JsonObject json, String key) {
        return json.has(key) && json.get(key).isJsonPrimitive();
    }
}
