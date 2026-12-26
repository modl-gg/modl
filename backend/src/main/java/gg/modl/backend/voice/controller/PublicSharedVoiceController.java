package gg.modl.backend.voice.controller;

import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.media.controller.MediaFileResponses;
import gg.modl.backend.transcription.transcript.ClipTranscripts;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.service.VoiceClipService;
import gg.modl.backend.voice.service.VoiceShareService;
import gg.modl.proto.modl.v1.SharedVoiceClipResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PUBLIC_SHARED_VOICE_CLIPS + "/{token}")
@RequiredArgsConstructor
public class PublicSharedVoiceController {
    private final VoiceShareService shares;
    private final ClientIpResolver clientIpResolver;
    private final ClipTranscripts transcripts;

    @GetMapping
    public SharedVoiceClipResponse shared(@PathVariable String token, HttpServletRequest request) {
        return shares.open(token, clientIpResolver.resolveNetwork(request))
            .map(shared -> VoiceClipProtoMapper.toShared(shared, transcripts.sharedTargetTranscripts(shared.clip().id())))
            .orElseThrow(VoiceFailures::shareNotFound);
    }

    @GetMapping("/file")
    public ResponseEntity<InputStreamResource> file(@PathVariable String token) {
        return shares.openFile(token)
            .map(file -> MediaFileResponses.serve(file, VoiceClipService.FILE_NAME))
            .orElseThrow(VoiceFailures::shareNotFound);
    }
}
