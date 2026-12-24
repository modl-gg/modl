package gg.modl.backend.instance.controller;

import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.instance.ModerationProcessingFacts.Facts;
import gg.modl.backend.instance.ModerationProcessingFacts;
import gg.modl.backend.livemoderation.settings.LiveModerationProtos;
import gg.modl.backend.voice.settings.VoiceSettingsProtos;
import gg.modl.proto.modl.v1.ModerationProcessingResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PublicModerationProcessingController {
    private final ModerationProcessingFacts facts;

    @GetMapping(RESTMappingV1.PUBLIC_MODERATION_PROCESSING)
    public ModerationProcessingResponse processing(HttpServletRequest request) {
        Facts current = facts.of(RequestUtil.getRequestServer(request));
        ModerationProcessingResponse.Builder response = ModerationProcessingResponse.newBuilder()
            .setVoiceEvidence(current.voiceEvidence())
            .setLiveChatMode(LiveModerationProtos.toProto(current.liveChatMode()))
            .setLiveVoiceMode(LiveModerationProtos.toProto(current.liveVoiceMode()))
            .setVoiceWindowSeconds(current.voiceWindowSeconds())
            .setVoiceClipSeconds(current.voiceClipSeconds())
            .setVoiceClipDays(current.voiceClipDays())
            .setVoiceLogDays(current.voiceLogDays())
            .setChatLogDays(current.chatLogDays())
            .setVoiceReportContextSpeakers(current.voiceReportContextSpeakers())
            .setVoiceContext(VoiceSettingsProtos.toProto(current.voiceCaptureContext()))
            .setPrivacyContact(current.privacyContact())
            .setChatReportAnalysis(current.ai().chatReports())
            .setAnalyzeVoiceReports(current.ai().voiceReports())
            .setLiveChatEscalation(current.ai().liveChat())
            .setLiveVoiceEscalation(current.ai().liveVoice());
        if (current.transcriptionProvider() != null) {
            response.setTranscriptionProvider(current.transcriptionProvider());
        }
        if (current.screeningProvider() != null) {
            response.setScreeningProvider(current.screeningProvider());
        }
        if (current.ai().active() && current.ai().provider() != null) {
            response.setAiProvider(current.ai().provider());
        }
        return response.build();
    }
}
