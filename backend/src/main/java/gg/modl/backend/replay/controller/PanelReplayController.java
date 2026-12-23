package gg.modl.backend.replay.controller;

import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.media.controller.MediaFileResponses;
import gg.modl.backend.replay.service.ReplayService;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.proto.modl.v1.PanelReplayResponse;
import gg.modl.proto.modl.v1.ReplayLabelResponse;
import gg.modl.proto.modl.v1.SubmitReplayLabelsRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_REPLAYS)
@RequiredArgsConstructor
public class PanelReplayController {
    static final String NOT_FOUND_CODE = "REPLAY_NOT_FOUND";
    static final String ALREADY_LABELED_CODE = "REPLAY_ALREADY_LABELED";

    private final ReplayService replayService;
    private final ReplayProtoMapper mapper;

    @GetMapping("/{replayId}")
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_ACCESS)
    public PanelReplayResponse getReplay(@PathVariable String replayId) {
        return replayService.getPanelReplay(replayId)
            .map(mapper::toPanelReplay)
            .orElseThrow(() -> new ResourceNotFoundException("Replay not found", NOT_FOUND_CODE));
    }

    @GetMapping("/{replayId}/file")
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_ACCESS)
    public ResponseEntity<Resource> getReplayFile(@PathVariable String replayId) {
        return replayService.completedFile(replayId)
            .map(file -> MediaFileResponses.serve(file, ReplayService.REPLAY_FILE_NAME))
            .orElseThrow(() -> new ResourceNotFoundException("Replay not found", NOT_FOUND_CODE));
    }

    @PostMapping("/{replayId}/label")
    @RequiresPanelPermission(PermissionService.PUNISHMENT_MODIFY)
    public ReplayLabelResponse submitLabels(@PathVariable String replayId, @RequestBody SubmitReplayLabelsRequest request) {
        return switch (replayService.submitLabels(replayId, mapper.toReplayLabels(request))) {
            case OK -> mapper.labelResponse("ok");
            case NOT_FOUND -> throw new ResourceNotFoundException("Replay not found", NOT_FOUND_CODE);
            case ALREADY_LABELED -> throw new ConflictException("Replay is already labeled", ALREADY_LABELED_CODE);
        };
    }
}
