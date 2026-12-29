package gg.modl.backend.api.minecraft;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import gg.modl.backend.support.ApiClient;
import gg.modl.backend.support.HttpIntegrationTest;
import gg.modl.backend.support.JsonHelper;
import gg.modl.backend.support.TestDataProvider;
import gg.modl.backend.support.TestPunishment;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

@HttpIntegrationTest
class MinecraftReportApiTest {
    private static final String REPORTS = "/v1/minecraft/reports";

    static ApiClient api;

    @BeforeAll
    static void setUp() {
        api = new ApiClient();
    }

    @Test
    void thePlayerReportsAreTheReportsAboutThatPlayer() throws Exception {
        JsonObject report = firstOpenReport();
        String reported = report.get("reportedPlayerUuid").getAsString();

        List<JsonObject> reports = reports(REPORTS + "/player/" + reported + "?status=all&limit=100");

        assertTrue(contains(reports, idOf(report)));
        assertTrue(reports.stream().allMatch(found -> reported.equals(found.get("reportedPlayerUuid").getAsString())));
    }

    @Test
    void aDismissedReportLeavesTheOpenList() throws Exception {
        String reportId = idOf(firstOpenReport());

        JsonHelper.assertStatus(api.minecraftPost(REPORTS + "/" + reportId + "/dismiss", Map.of(
            "console", true,
            "dismissedBy", "TestBot",
            "reason", "API test - dismissed for testing"
        )), 200);

        assertFalse(contains(openReports(), reportId));
    }

    @Test
    void aReportResolvedWithAPunishmentLeavesTheOpenList() throws Exception {
        JsonObject report = firstOpenReport();
        UUID reported = UUID.fromString(report.get("reportedPlayerUuid").getAsString());
        int typeOrdinal = TestDataProvider.getPunishmentTypeForOfflinePlayers().ordinal();

        try (TestPunishment punishment = TestPunishment.create(api, reported, typeOrdinal)) {
            JsonHelper.assertStatus(api.minecraftPost(REPORTS + "/" + idOf(report) + "/resolve", Map.of(
                "resolvedBy", "TestBot",
                "resolution", "API test - resolved for testing",
                "punishmentId", punishment.id(),
                "console", true
            )), 200);
        }

        assertFalse(contains(openReports(), idOf(report)));
    }

    private static JsonObject firstOpenReport() throws Exception {
        List<JsonObject> open = openReports();
        assertFalse(open.isEmpty(), "The fixture must provide reports");
        return open.getFirst();
    }

    private static List<JsonObject> openReports() throws Exception {
        return reports(REPORTS + "?status=open&limit=100");
    }

    private static List<JsonObject> reports(String path) throws Exception {
        var response = api.minecraftGet(path);
        JsonHelper.assertStatus(response, 200);
        return JsonHelper.parseObject(response.body()).getAsJsonArray("reports").asList().stream()
            .map(report -> report.getAsJsonObject())
            .toList();
    }

    private static boolean contains(List<JsonObject> reports, String id) {
        return reports.stream().anyMatch(report -> id.equals(idOf(report)));
    }

    private static String idOf(JsonObject report) {
        return report.get("id").getAsString();
    }
}
