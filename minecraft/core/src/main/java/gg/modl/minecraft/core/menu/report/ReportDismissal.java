package gg.modl.minecraft.core.menu.report;

import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.http.ApiFailures;
import gg.modl.minecraft.core.menu.base.StaffViewer;
import gg.modl.minecraft.core.staff.action.AuthorizedStaff;
import gg.modl.minecraft.core.staff.action.StaffRequirements;

import java.util.UUID;

public final class ReportDismissal {
    private static final String REASON_KEY = "menus.report_actions.dismissal_reason";

    private ReportDismissal() {}

    public static void dismiss(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                               String reportId, Runnable onDismissed) {
        new StaffViewer(platform, viewerUuid).authorizeAs(StaffRequirements.CLOSE_REPORTS)
                .ifPresent(issuer -> dismiss(platform, httpClient, viewerUuid, viewerName, reportId, issuer, onDismissed));
    }

    private static void dismiss(Platform platform, ModlHttpClient httpClient, UUID viewerUuid, String viewerName,
                                String reportId, AuthorizedStaff issuer, Runnable onDismissed) {
        platform.sendMessage(viewerUuid, PluginServices.locale().text("menus.common.dismissing_report"));
        String reason = PluginServices.locale().text(REASON_KEY).plainText();
        httpClient.dismissReport(reportId, viewerName, reason, issuer.actionIssuer()).thenAccept(v -> {
            platform.sendMessage(viewerUuid, PluginServices.locale().text("menus.common.report_dismissed"));
            onDismissed.run();
        }).exceptionally(e -> {
            platform.sendMessage(viewerUuid,
                    ApiFailures.describe(PluginServices.locale(), "menus.common.dismiss_report_failed", e));
            return null;
        });
    }
}
