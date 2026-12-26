package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.api.http.response.ReportsResponse;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Value
public class ListedReport {
    String id;
    String type;
    @Nullable String reporterName;
    @Nullable String reportedPlayerName;
    @Nullable UUID reportedPlayerUuid;
    String content;
    String status;
    @Nullable Instant date;

    public static List<ListedReport> allOf(ReportsResponse response) {
        List<ListedReport> reports = new ArrayList<>();
        for (ReportsResponse.Report report : ReportRenderUtil.loadedReports(response)) reports.add(of(report));
        return reports;
    }

    private static ListedReport of(ReportsResponse.Report report) {
        return new ListedReport(
                report.getId(),
                ReportRenderUtil.normalizeReportType(report),
                report.getReporterName(),
                report.getReportedPlayerName(),
                ReportRenderUtil.parseReportedPlayerUuid(report),
                ReportRenderUtil.getReportContent(report),
                report.getStatus(),
                report.getCreatedAt());
    }
}
