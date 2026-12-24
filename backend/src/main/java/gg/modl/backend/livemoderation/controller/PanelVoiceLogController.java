package gg.modl.backend.livemoderation.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.livemoderation.voice.VoiceLogs;
import gg.modl.backend.log.repository.VoiceLogRow;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.proto.modl.v1.PlayerVoiceLog;
import gg.modl.proto.modl.v1.PlayerVoiceLogsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_PLAYERS + "/{playerUuid}/voice-logs")
@RequiresPanelPermission(rule = PanelAccessRule.PLAYER_VIEW_WITH_PERMISSION, value = PermissionService.STAFF_VOICELOGS)
@RequiredArgsConstructor
public class PanelVoiceLogController {
    private final VoiceLogs logs;

    @GetMapping
    public PlayerVoiceLogsResponse logs(@PathVariable String playerUuid) {
        PlayerVoiceLogsResponse.Builder response = PlayerVoiceLogsResponse.newBuilder();
        logs.recentOf(playerUuid).forEach(row -> response.addEntries(toProto(row)));
        return response.build();
    }

    private static PlayerVoiceLog toProto(VoiceLogRow row) {
        PlayerVoiceLog.Builder entry = PlayerVoiceLog.newBuilder()
            .setId(String.valueOf(row.id()))
            .setKind(switch (row.kind()) {
                case TRANSCRIPT -> gg.modl.proto.modl.v1.VoiceLogKind.VOICE_LOG_KIND_TRANSCRIPT;
                case DISRUPTIVE -> gg.modl.proto.modl.v1.VoiceLogKind.VOICE_LOG_KIND_DISRUPTIVE;
            })
            .setServerName(row.serverName())
            .setStartedAt(toTimestamp(row.startedAt()))
            .setEndedAt(toTimestamp(row.endedAt()));
        String text = row.text();
        if (text != null) {
            entry.setText(text);
        }
        String clipId = row.segmentClipId();
        if (clipId != null) {
            entry.setClipId(clipId);
        }
        return entry.build();
    }
}
