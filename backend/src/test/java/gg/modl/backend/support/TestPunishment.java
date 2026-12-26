package gg.modl.backend.support;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;

public final class TestPunishment implements AutoCloseable {
    private static final String PUNISHMENTS = "/v1/minecraft/punishments/";
    private static final String ISSUER_NAME = "TestBot";

    private final ApiClient api;
    private final String id;

    private TestPunishment(ApiClient api, String id) {
        this.api = api;
        this.id = id;
    }

    public static TestPunishment create(ApiClient api, UUID target, int typeOrdinal) throws IOException, InterruptedException {
        HttpResponse<String> created = api.minecraftPost(PUNISHMENTS + "dynamic", Map.of(
            "targetUuid", target.toString(),
            "console", true,
            "issuerName", ISSUER_NAME,
            "type_ordinal", typeOrdinal,
            "reason", "Backend test punishment",
            "duration", 60,
            "severity", "LOW",
            "status", "ACTIVE"));
        JsonHelper.assertStatus(created, 200);
        return new TestPunishment(api, JsonHelper.parseObject(created.body()).get("punishmentId").getAsString());
    }

    public String id() {
        return id;
    }

    @Override
    public void close() throws IOException, InterruptedException {
        JsonHelper.assertStatus(api.minecraftPost(PUNISHMENTS + id + "/pardon", Map.of(
            "console", true,
            "issuerName", ISSUER_NAME,
            "reason", "Backend test cleanup")), 200);
    }
}
