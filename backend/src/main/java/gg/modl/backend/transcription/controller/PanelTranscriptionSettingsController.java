package gg.modl.backend.transcription.controller;

import gg.modl.backend.ai.catalog.OpenAiModelListing;
import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.settings.controller.AiSettingsProtoMapper;
import gg.modl.backend.settings.controller.ChangesNoSettings;
import gg.modl.backend.transcription.probe.TranscriptionProbeService;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.settings.TranscriptionSettingsView;
import gg.modl.backend.transcription.job.TranscriptionJobs;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import gg.modl.proto.modl.v1.AiModelsResponse;
import gg.modl.proto.modl.v1.ListAiModelsRequest;
import gg.modl.proto.modl.v1.SaveTranscriptionConnectionRequest;
import gg.modl.proto.modl.v1.TestTranscriptionConnectionRequest;
import gg.modl.proto.modl.v1.TranscriptionSettingsResponse;
import gg.modl.proto.modl.v1.TranscriptionTestResponse;
import gg.modl.proto.modl.v1.UpdateTranscriptionSettingsRequest;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_SETTINGS + "/transcription")
@RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
@RequiredArgsConstructor
public class PanelTranscriptionSettingsController {
    private final TranscriptionSettingsService settingsService;
    private final OpenAiModelListing modelListing;
    private final TranscriptionProbeService probeService;
    private final TranscriptionUsage usage;
    private final TranscriptionJobs jobs;

    @GetMapping
    public TranscriptionSettingsResponse getSettings() {
        return toResponse(settingsService.view());
    }

    @PutMapping
    public TranscriptionSettingsResponse updateSettings(@RequestBody UpdateTranscriptionSettingsRequest body,
                                                        HttpServletRequest request) {
        return toResponse(settingsService.updateSettings(RequestUtil.requireSessionEmail(request),
            TranscriptionSettingsProtoMapper.toUpdate(body)));
    }

    @PutMapping("/connections/{provider}")
    public TranscriptionSettingsResponse saveConnection(@PathVariable String provider,
                                                        @RequestBody SaveTranscriptionConnectionRequest body,
                                                        HttpServletRequest request) {
        return toResponse(settingsService.saveConnection(RequestUtil.requireSessionEmail(request), provider,
            TranscriptionSettingsProtoMapper.toInput(body)));
    }

    @DeleteMapping("/connections/{provider}")
    public TranscriptionSettingsResponse deleteConnection(@PathVariable String provider, HttpServletRequest request) {
        return toResponse(settingsService.deleteConnection(RequestUtil.requireSessionEmail(request), provider));
    }

    @PostMapping("/models")
    @ChangesNoSettings
    public AiModelsResponse listModels(@RequestBody ListAiModelsRequest body) {
        TranscriptionConnection connection = settingsService.draft(TranscriptionSettingsProtoMapper.toListingDraft(body.getConnection()), false);
        return AiSettingsProtoMapper.toResponse(connection.provider().listsModels()
            ? modelListing.list(connection.baseUrl(), connection.apiKey(), body.getRefresh())
            : modelListing.unsupported());
    }

    @PostMapping("/test")
    public TranscriptionTestResponse testConnection(@RequestBody TestTranscriptionConnectionRequest body) {
        TranscriptionConnection connection = settingsService.draft(TranscriptionSettingsProtoMapper.toDraft(body.getConnection()), true);
        return TranscriptionSettingsProtoMapper.toResponse(probeService.test(connection));
    }

    private TranscriptionSettingsResponse toResponse(TranscriptionSettingsView view) {
        return TranscriptionSettingsProtoMapper.toResponse(view, usage.snapshot(), jobs.queued());
    }
}
