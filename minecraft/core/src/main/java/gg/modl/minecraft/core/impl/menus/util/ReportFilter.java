package gg.modl.minecraft.core.impl.menus.util;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ReportFilter {
    public static final ReportFilter OPEN_REPORTS =
            new ReportFilter(ReportRenderUtil.ALL_REPORT_TYPES, ReportRenderUtil.OPEN_STATUS);

    String type;
    String status;

    public ReportFilter nextType() {
        return new ReportFilter(ReportRenderUtil.REPORT_TYPE_FILTERS.next(type), status);
    }

    public ReportFilter oppositeStatus() {
        return new ReportFilter(type, ReportRenderUtil.oppositeStatus(status));
    }

    public @Nullable String typeParameter() {
        return ReportRenderUtil.typeParameter(type);
    }

    public boolean includes(ListedReport report) {
        boolean typeMatches = ReportRenderUtil.ALL_REPORT_TYPES.equals(type) || type.equalsIgnoreCase(report.getType());
        return typeMatches && ReportRenderUtil.matchesStatusFilter(status, report.getStatus());
    }
}
