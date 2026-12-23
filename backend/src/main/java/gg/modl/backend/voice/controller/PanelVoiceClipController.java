package gg.modl.backend.voice.controller;

import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.media.access.MediaAccessEntry;
import gg.modl.backend.media.access.MediaAccessKind;
import gg.modl.backend.media.access.MediaAccessLog;
import gg.modl.backend.media.controller.MediaFileResponses;
import gg.modl.backend.media.controller.MediaShareProtoMapper;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.transcription.transcript.ClipTranscripts;
import gg.modl.backend.voice.service.VoiceClipDetails;
import gg.modl.backend.voice.service.VoiceClipLabelService;
import gg.modl.backend.voice.service.VoiceClipService;
import gg.modl.backend.voice.service.VoiceClipStaffService;
import gg.modl.backend.voice.service.VoiceShareService;
import gg.modl.proto.modl.v1.CreateMediaShareRequest;
import gg.modl.proto.modl.v1.CreateMediaShareResponse;
import gg.modl.proto.modl.v1.DeleteVoiceClipRequest;
import gg.modl.proto.modl.v1.MediaAccessResponse;
import gg.modl.proto.modl.v1.MediaSharesResponse;
import gg.modl.proto.modl.v1.PreserveVoiceClipRequest;
import gg.modl.proto.modl.v1.SubmitVoiceClipLabelsRequest;
import gg.modl.proto.modl.v1.VoiceClipResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_VOICE_CLIPS + "/{clipId}")
@RequiredArgsConstructor
public class PanelVoiceClipController {
    private final VoiceClipStaffService clips;
    private final VoiceShareService shares;
    private final VoiceClipLabelService labels;
    private final ClipTranscripts transcripts;

    @GetMapping
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.VOICE_LISTEN)
    public VoiceClipResponse clip(@PathVariable String clipId) {
        return response(clips.details(clipId));
    }

    @GetMapping("/file")
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.VOICE_LISTEN)
    public ResponseEntity<Resource> file(@PathVariable String clipId, @RequestParam(defaultValue = "false") boolean download,
                                         HttpServletRequest request) {
        return MediaFileResponses.serve(clips.file(RequestUtil.getRequestServer(request), RequestUtil.getSessionEmail(request),
            clipId, download ? MediaAccessKind.DOWNLOAD : MediaAccessKind.PLAY), VoiceClipService.FILE_NAME);
    }

    @PostMapping("/preserve")
    @RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
    public VoiceClipResponse preserve(@PathVariable String clipId, @RequestBody PreserveVoiceClipRequest body,
                                      HttpServletRequest request) {
        return response(clips.preserve(RequestUtil.getRequestServer(request), RequestUtil.requireSessionEmail(request), clipId,
            body.getReason()));
    }

    @DeleteMapping("/preserve")
    @RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
    public VoiceClipResponse release(@PathVariable String clipId, @RequestBody PreserveVoiceClipRequest body,
                                     HttpServletRequest request) {
        return response(clips.release(RequestUtil.getRequestServer(request), RequestUtil.requireSessionEmail(request), clipId,
            body.getReason()));
    }

    @PostMapping("/label")
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.VOICE_LISTEN)
    public VoiceClipResponse label(@PathVariable String clipId, @RequestBody SubmitVoiceClipLabelsRequest body,
                                   HttpServletRequest request) {
        labels.submit(RequestUtil.getRequestServer(request), RequestUtil.requireSessionEmail(request), clipId,
            VoiceClipProtoMapper.labelInputs(body));
        return response(clips.details(clipId));
    }

    @DeleteMapping
    @RequiresPanelPermission(PermissionService.PUNISHMENT_MODIFY)
    public ResponseEntity<Void> delete(@PathVariable String clipId, @RequestBody DeleteVoiceClipRequest body,
                                       HttpServletRequest request) {
        clips.delete(RequestUtil.getRequestServer(request), RequestUtil.requireSessionEmail(request), clipId, body.getReason());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/access")
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.VOICE_LISTEN)
    public MediaAccessResponse access(@PathVariable String clipId) {
        List<MediaAccessEntry> entries = clips.details(clipId).access();
        MediaAccessResponse.Builder response = MediaAccessResponse.newBuilder()
            .setHasMore(entries.size() >= MediaAccessLog.MAX_LISTED);
        entries.forEach(entry -> response.addEntries(MediaShareProtoMapper.toProto(entry)));
        return response.build();
    }

    @PostMapping("/shares")
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.VOICE_SHARE)
    public CreateMediaShareResponse createShare(@PathVariable String clipId, @RequestBody CreateMediaShareRequest body,
                                                HttpServletRequest request) {
        return MediaShareProtoMapper.toCreated(shares.create(RequestUtil.getRequestServer(request),
            RequestUtil.requireSessionEmail(request), clipId, MediaShareProtoMapper.expiryOf(body, MediaKind.VOICE)));
    }

    @GetMapping("/shares")
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.VOICE_SHARE)
    public MediaSharesResponse listShares(@PathVariable String clipId) {
        return MediaShareProtoMapper.toList(shares.list(clipId), shares.expiries());
    }

    @DeleteMapping("/shares/{shareId}")
    @RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.VOICE_SHARE)
    public MediaSharesResponse revokeShare(@PathVariable String clipId, @PathVariable String shareId, HttpServletRequest request) {
        return MediaShareProtoMapper.toList(shares.revoke(RequestUtil.getRequestServer(request),
            RequestUtil.requireSessionEmail(request), clipId, shareId), shares.expiries());
    }

    private VoiceClipResponse response(VoiceClipDetails details) {
        String clipId = details.clip().id();
        return VoiceClipProtoMapper.toResponse(details, transcripts.of(clipId), labels.labels(clipId));
    }
}
