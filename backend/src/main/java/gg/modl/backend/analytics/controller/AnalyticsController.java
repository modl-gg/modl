package gg.modl.backend.analytics.controller;

import gg.modl.backend.analytics.service.AnalyticsService;
import gg.modl.backend.analytics.service.PlayerActivitySummary;
import gg.modl.backend.analytics.service.PunishmentAnalytics;
import gg.modl.backend.analytics.service.TicketAnalytics;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.PlayerActivityResponse;
import gg.modl.proto.modl.v1.PunishmentAnalyticsResponse;
import gg.modl.proto.modl.v1.TicketAnalyticsResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_ANALYTICS)
@RequiresPanelPermission(PermissionService.ADMIN_AUDIT_VIEW_ANALYTICS)
@RequiredArgsConstructor
public class AnalyticsController {
    private final AnalyticsService analyticsService;

    @GetMapping("/tickets")
    public ResponseEntity<TicketAnalyticsResponse> getTicketAnalytics(
        @RequestParam(defaultValue = "30d") String period,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        TicketAnalytics analytics = analyticsService.getTicketAnalytics(server, period);

        return ResponseEntity.ok(AnalyticsProtoMapper.toTicketAnalytics(analytics));
    }

    @GetMapping("/punishments")
    public ResponseEntity<PunishmentAnalyticsResponse> getPunishmentAnalytics(
        @RequestParam(defaultValue = "30d") String period,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        PunishmentAnalytics analytics = analyticsService.getPunishmentAnalytics(server, period);

        return ResponseEntity.ok(AnalyticsProtoMapper.toPunishmentAnalytics(analytics));
    }

    @GetMapping("/player-activity")
    public ResponseEntity<PlayerActivityResponse> getPlayerActivityAnalytics(
        @RequestParam(defaultValue = "30d") String period,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        PlayerActivitySummary analytics = analyticsService.getPlayerActivityAnalytics(server, period);

        return ResponseEntity.ok(AnalyticsProtoMapper.toPlayerActivity(analytics));
    }
}
