package gg.modl.minecraft.core.impl.commands.staff;

import com.google.gson.Gson;
import gg.modl.minecraft.api.http.response.StatusReportResponse;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.impl.http.proto.StatusProtoMapper;
import gg.modl.proto.modl.v1.StatusEntry;
import gg.modl.proto.modl.v1.StatusLevel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PluginStatusReportTest {
    private static final String BACKEND_REPORT = "Database\nEngine: sqlite\n\nStorage\nUsed: 1 MB\n";

    @Test
    void blankLinesOfTheBackendReportStayBlank() {
        StatusReportResponse backend = StatusProtoMapper.toStatusReportResponse(
            gg.modl.proto.modl.v1.StatusReportResponse.newBuilder()
                .setReport(BACKEND_REPORT)
                .addEntries(StatusEntry.newBuilder().setKey("storage.used").setLevel(StatusLevel.STATUS_LEVEL_OK))
                .build());
        PluginStatusReport report = new PluginStatusReport("3.0.0", "Paper", "1.21.11", "21", () -> CoreState.RUNNING, "");

        List<String> lines = report.withBackend(backend);

        assertFalse(lines.contains("-"));
        assertEquals("", lines.get(lines.indexOf("Engine: sqlite") + 1));
        assertEquals("Used: 1 MB", lines.get(lines.size() - 1));
        assertEquals("Update: up to date", lines.get(5));
        assertEquals("Panel URL: -", lines.get(6));
    }

    @Test
    void theJsonClientReadsTheReportFromTheProtoJsonShape() {
        String body = "{\"entries\":[{\"key\":\"storage.used\",\"section\":\"Storage\",\"label\":\"Used\",\"value\":\"1 MB\","
            + "\"level\":\"STATUS_LEVEL_OK\"}],\"report\":\"Database\\nEngine: sqlite\\n\\nStorage\\nUsed: 1 MB\\n\","
            + "\"generatedAt\":\"2026-06-15T14:00:00Z\"}";

        StatusReportResponse backend = new Gson().fromJson(body, StatusReportResponse.class);

        assertEquals(BACKEND_REPORT, backend.getReport());
    }
}
