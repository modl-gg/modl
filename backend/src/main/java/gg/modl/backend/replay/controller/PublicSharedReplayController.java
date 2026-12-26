package gg.modl.backend.replay.controller;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.web.ClientIpResolver;
import gg.modl.backend.media.controller.MediaFileResponses;
import gg.modl.backend.replay.service.ReplayService;
import gg.modl.backend.replay.share.ReplayShareService;
import gg.modl.proto.modl.v1.SharedReplayResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PUBLIC_SHARED_REPLAYS + "/{token}")
@RequiredArgsConstructor
public class PublicSharedReplayController {
    private final ReplayShareService shareService;
    private final ClientIpResolver clientIpResolver;

    @GetMapping
    public SharedReplayResponse sharedReplay(@PathVariable String token, HttpServletRequest request) {
        return shareService.open(RequestUtil.getRequestServer(request), token, clientIpResolver.resolveNetwork(request))
            .map(ReplayShareProtoMapper::toShared)
            .orElseThrow(PublicSharedReplayController::notFound);
    }

    @GetMapping("/file")
    public ResponseEntity<InputStreamResource> sharedReplayFile(@PathVariable String token) {
        return shareService.openFile(token)
            .map(file -> MediaFileResponses.serve(file, ReplayService.REPLAY_FILE_NAME))
            .orElseThrow(PublicSharedReplayController::notFound);
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Shared replay not found", ReplayShareService.SHARE_NOT_FOUND);
    }
}
