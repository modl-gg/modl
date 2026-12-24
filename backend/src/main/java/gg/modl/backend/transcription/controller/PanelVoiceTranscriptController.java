package gg.modl.backend.transcription.controller;

import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.transcription.provider.TranscriptionProviderCatalog;
import gg.modl.backend.transcription.transcript.VoiceTranscriptService;
import gg.modl.proto.modl.v1.TranscribeVoiceClipRequest;
import gg.modl.proto.modl.v1.VoiceTranscriptResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_VOICE_CLIPS + "/{clipId}")
@RequiredArgsConstructor
public class PanelVoiceTranscriptController {
    private final VoiceTranscriptService transcripts;
    private final TranscriptionProviderCatalog catalog;

    @GetMapping("/transcript")
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.VOICE_LISTEN)
    public VoiceTranscriptResponse transcript(@PathVariable String clipId, HttpServletRequest request) {
        VoiceTranscriptService.TranscriptView view = transcripts.read(RequestUtil.getRequestServer(request),
            RequestUtil.getSessionEmail(request), clipId);
        return VoiceTranscriptProtoMapper.toResponse(view, catalog::find);
    }

    @PostMapping("/transcribe")
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.VOICE_LISTEN)
    public VoiceTranscriptResponse transcribe(@PathVariable String clipId, @RequestBody TranscribeVoiceClipRequest body,
                                              HttpServletRequest request) {
        VoiceTranscriptService.TranscriptView view = transcripts.transcribe(RequestUtil.getRequestServer(request),
            RequestUtil.requireSessionEmail(request), clipId, body.getAllTracks());
        return VoiceTranscriptProtoMapper.toResponse(view, catalog::find);
    }
}
