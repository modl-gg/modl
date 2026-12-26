package gg.modl.backend.livemoderation.controller;

import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.livemoderation.LiveModerationReports;
import gg.modl.backend.livemoderation.rules.LiveRuleTester;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsService;
import gg.modl.backend.livemoderation.settings.LiveRulesProtos;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.settings.controller.AcknowledgementProtoMapper;
import gg.modl.backend.settings.controller.ChangesNoSettings;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.proto.modl.v1.LiveModerationHealthResponse;
import gg.modl.proto.modl.v1.LiveModerationProjectionResponse;
import gg.modl.proto.modl.v1.LiveModerationSettingsEnvelope;
import gg.modl.proto.modl.v1.LiveModerationStatsResponse;
import gg.modl.proto.modl.v1.LiveRuleTestRequest;
import gg.modl.proto.modl.v1.LiveRuleTestResponse;
import gg.modl.proto.modl.v1.UpdateLiveModerationSettingsRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_SETTINGS_LIVE_MODERATION)
@RequiresPanelPermission(view = PermissionService.ADMIN_SETTINGS_VIEW, modify = PermissionService.ADMIN_SETTINGS_MODIFY)
@RequiredArgsConstructor
public class PanelLiveModerationController {
    private final LiveModerationSettingsService settingsService;
    private final LiveRuleTester tester;
    private final LiveModerationReports reports;
    private final Clock clock;

    @GetMapping
    public LiveModerationSettingsEnvelope getSettings() {
        return envelope(settingsService.view());
    }

    @PutMapping
    public LiveModerationSettingsEnvelope updatePolicy(@RequestBody UpdateLiveModerationSettingsRequest body, HttpServletRequest request) {
        return update(SettingsFieldGroup.POLICY, body, request);
    }

    @PutMapping("/data-flow")
    @RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
    public LiveModerationSettingsEnvelope updateDataFlow(@RequestBody UpdateLiveModerationSettingsRequest body,
                                                         HttpServletRequest request) {
        return update(SettingsFieldGroup.DATA_FLOW, body, request);
    }

    @PostMapping("/test")
    @ChangesNoSettings
    @RequiresPanelPermission(PermissionService.ADMIN_SETTINGS_MODIFY)
    public LiveRuleTestResponse test(@RequestBody LiveRuleTestRequest body) {
        return LiveModerationReportMapper.toProto(tester.test(body.getText(),
            body.hasRules() ? LiveRulesProtos.fromProto(body.getRules()) : null));
    }

    @GetMapping("/stats")
    public LiveModerationStatsResponse stats() {
        return LiveModerationReportMapper.toProto(reports.outcomes());
    }

    @GetMapping("/health")
    public LiveModerationHealthResponse health() {
        return LiveModerationReportMapper.toProto(reports.health(), clock.instant());
    }

    @GetMapping("/projection")
    public LiveModerationProjectionResponse projection() {
        return LiveModerationReportMapper.toProto(reports.projection());
    }

    private LiveModerationSettingsEnvelope update(SettingsFieldGroup group, UpdateLiveModerationSettingsRequest body,
                                                  HttpServletRequest request) {
        return envelope(settingsService.update(RequestUtil.getRequestServer(request), RequestUtil.requireSessionEmail(request), group,
            body.getExpectedVersion(), LiveModerationProtoMapper.fromProto(body),
            AcknowledgementProtoMapper.toInputs(body.getAcknowledgementsList())));
    }

    private LiveModerationSettingsEnvelope envelope(VersionedSettings<LiveModerationSettings> versioned) {
        return LiveModerationProtoMapper.toEnvelope(versioned, settingsService.rulesRevision(versioned.data()),
            new LiveModerationProtoMapper.ModelReadiness(settingsService.screeningKind(),
                settingsService.screeningAcknowledgementMissing(), settingsService.escalationReady()),
            new LiveModerationProtoMapper.VoiceReadiness(settingsService.voiceTranscriptionReady(), settingsService.voiceEveryoneAllowed(),
                settingsService.acknowledgements()));
    }
}
