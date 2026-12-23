package gg.modl.backend.voice.controller;

import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.voice.settings.VoiceChatSettingsService;
import gg.modl.proto.modl.v1.UpdateVoiceChatSettingsRequest;
import gg.modl.proto.modl.v1.VoiceChatSettingsEnvelope;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_SETTINGS_VOICE_CHAT)
@RequiresPanelPermission(view = PermissionService.ADMIN_SETTINGS_VIEW, modify = PermissionService.ADMIN_SETTINGS_MODIFY)
@RequiredArgsConstructor
public class PanelVoiceChatSettingsController {
    private final VoiceChatSettingsService settingsService;

    @GetMapping
    public VoiceChatSettingsEnvelope getSettings() {
        return VoiceChatSettingsProtoMapper.toEnvelope(settingsService.view());
    }

    @PutMapping
    public VoiceChatSettingsEnvelope updatePolicy(@RequestBody UpdateVoiceChatSettingsRequest body, HttpServletRequest request) {
        return update(SettingsFieldGroup.POLICY, body, request);
    }

    @PutMapping("/data-flow")
    @RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
    public VoiceChatSettingsEnvelope updateDataFlow(@RequestBody UpdateVoiceChatSettingsRequest body,
                                                    HttpServletRequest request) {
        return update(SettingsFieldGroup.DATA_FLOW, body, request);
    }

    private VoiceChatSettingsEnvelope update(SettingsFieldGroup group, UpdateVoiceChatSettingsRequest body,
                                             HttpServletRequest request) {
        return VoiceChatSettingsProtoMapper.toEnvelope(settingsService.update(RequestUtil.getRequestServer(request),
            RequestUtil.requireSessionEmail(request), group, body.getExpectedVersion(),
            VoiceChatSettingsProtoMapper.fromProto(body)));
    }
}
