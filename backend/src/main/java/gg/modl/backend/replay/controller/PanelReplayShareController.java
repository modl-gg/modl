package gg.modl.backend.replay.controller;

import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.controller.MediaShareProtoMapper;
import gg.modl.backend.replay.share.ReplayShareService;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.proto.modl.v1.CreateMediaShareRequest;
import gg.modl.proto.modl.v1.CreateMediaShareResponse;
import gg.modl.proto.modl.v1.MediaSharesResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_REPLAYS + "/{replayId}/shares")
@RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.REPLAY_SHARE)
@RequiredArgsConstructor
public class PanelReplayShareController {
    private final ReplayShareService shareService;

    @PostMapping
    public CreateMediaShareResponse create(@PathVariable String replayId, @RequestBody CreateMediaShareRequest body,
                                            HttpServletRequest request) {
        return MediaShareProtoMapper.toCreated(shareService.create(RequestUtil.getRequestServer(request),
            RequestUtil.requireSessionEmail(request), replayId, MediaShareProtoMapper.expiryOf(body, MediaKind.REPLAY)));
    }

    @GetMapping
    public MediaSharesResponse list(@PathVariable String replayId) {
        return MediaShareProtoMapper.toList(shareService.list(replayId), shareService.expiries());
    }

    @DeleteMapping("/{shareId}")
    public MediaSharesResponse revoke(@PathVariable String replayId, @PathVariable String shareId, HttpServletRequest request) {
        return MediaShareProtoMapper.toList(shareService.revoke(RequestUtil.getRequestServer(request),
            RequestUtil.requireSessionEmail(request), replayId, shareId), shareService.expiries());
    }
}
