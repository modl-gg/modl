package gg.modl.backend.screening.controller;

import gg.modl.backend.ai.catalog.OpenAiModelListing;
import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.screening.probe.ScreeningProbeService;
import gg.modl.backend.screening.settings.ScreeningConnection;
import gg.modl.backend.screening.settings.ScreeningSettingsService;
import gg.modl.backend.screening.settings.ScreeningSettingsView;
import gg.modl.backend.screening.usage.ScreeningUsage;
import gg.modl.backend.settings.controller.AcknowledgementProtoMapper;
import gg.modl.backend.settings.controller.AiSettingsProtoMapper;
import gg.modl.backend.settings.controller.ChangesNoSettings;
import gg.modl.proto.modl.v1.AiModelsResponse;
import gg.modl.proto.modl.v1.ListAiModelsRequest;
import gg.modl.proto.modl.v1.SaveScreeningConnectionRequest;
import gg.modl.proto.modl.v1.ScreeningSettingsResponse;
import gg.modl.proto.modl.v1.ScreeningTestResponse;
import gg.modl.proto.modl.v1.TestScreeningConnectionRequest;
import gg.modl.proto.modl.v1.UpdateScreeningSettingsRequest;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_SETTINGS + "/screening")
@RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
@RequiredArgsConstructor
public class PanelScreeningSettingsController {
    private final ScreeningSettingsService settingsService;
    private final ScreeningProbeService probeService;
    private final ScreeningUsage usage;
    private final OpenAiModelListing modelListing;

    @GetMapping
    public ScreeningSettingsResponse getSettings() {
        return toResponse(settingsService.view());
    }

    @PutMapping
    public ScreeningSettingsResponse updateSettings(@RequestBody UpdateScreeningSettingsRequest body, HttpServletRequest request) {
        return toResponse(settingsService.updateSettings(RequestUtil.requireSessionEmail(request),
            body.hasLimitsUpdate() ? ScreeningSettingsProtoMapper.toLimitsUpdate(body.getLimitsUpdate()) : null,
            AcknowledgementProtoMapper.toInputs(body.getAcknowledgementsList())));
    }

    @PutMapping("/connection")
    public ScreeningSettingsResponse saveConnection(@RequestBody SaveScreeningConnectionRequest body, HttpServletRequest request) {
        return toResponse(settingsService.saveConnection(RequestUtil.requireSessionEmail(request),
            ScreeningSettingsProtoMapper.toInput(body), AcknowledgementProtoMapper.toInputs(body.getAcknowledgementsList())));
    }

    @DeleteMapping("/connection")
    public ScreeningSettingsResponse deleteConnection(HttpServletRequest request) {
        return toResponse(settingsService.deleteConnection(RequestUtil.requireSessionEmail(request)));
    }

    @PostMapping("/test")
    public ScreeningTestResponse testConnection(@RequestBody TestScreeningConnectionRequest body) {
        return ScreeningSettingsProtoMapper.toResponse(probeService.test(
            settingsService.draft(ScreeningSettingsProtoMapper.toInput(body.getConnection()), true)));
    }

    @PostMapping("/models")
    @ChangesNoSettings
    public AiModelsResponse listModels(@RequestBody ListAiModelsRequest body) {
        ScreeningConnection connection = settingsService.draft(ScreeningSettingsProtoMapper.toListingInput(body.getConnection()), false);
        return AiSettingsProtoMapper.toResponse(modelListing.list(connection.baseUrl(), connection.apiKey(), body.getRefresh()));
    }

    private ScreeningSettingsResponse toResponse(ScreeningSettingsView view) {
        return ScreeningSettingsProtoMapper.toResponse(view, usage.health());
    }
}
