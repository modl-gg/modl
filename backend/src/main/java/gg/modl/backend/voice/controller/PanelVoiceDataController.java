package gg.modl.backend.voice.controller;

import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.voice.VoiceFailures;
import gg.modl.backend.voice.service.VoiceDataService;
import gg.modl.backend.voice.service.VoiceDataService.VoiceDataExport;
import gg.modl.backend.voice.service.VoiceExemptionService;
import gg.modl.proto.modl.v1.SetVoiceExemptRequest;
import gg.modl.proto.modl.v1.VoiceDataExportResponse;
import gg.modl.proto.modl.v1.VoiceDataPurgeResponse;
import gg.modl.proto.modl.v1.VoiceDataRequest;
import gg.modl.proto.modl.v1.VoiceExemptResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
@RequestMapping(RESTMappingV1.PANEL_PLAYERS + "/{playerUuid}")
@RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
@RequiredArgsConstructor
public class PanelVoiceDataController {
    private final VoiceDataService voiceData;
    private final VoiceExemptionService exemptions;

    @PostMapping("/voice-data/export")
    public VoiceDataExportResponse export(@PathVariable String playerUuid, @RequestBody VoiceDataRequest body,
                                          HttpServletRequest request) {
        VoiceDataExport export = voiceData.export(RequestUtil.getRequestServer(request), RequestUtil.requireSessionEmail(request),
            playerUuid, body.getReason());
        return VoiceClipProtoMapper.toExport(export,
            RESTMappingV1.PANEL_PLAYERS + "/" + export.playerUuid() + "/voice-data/export/" + export.token());
    }

    @GetMapping("/voice-data/export/{token}")
    public ResponseEntity<StreamingResponseBody> archive(@PathVariable String playerUuid, @PathVariable String token) {
        String player = voiceData.exportedPlayer(token)
            .filter(exported -> exported.equals(UuidUtils.normalize(playerUuid)))
            .orElseThrow(VoiceFailures::exportNotFound);
        StreamingResponseBody body = out -> voiceData.writeArchive(player, out);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("application/zip"))
            .cacheControl(CacheControl.noStore().cachePrivate())
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename("voice-data-" + player + ".zip").build().toString())
            .body(body);
    }

    @PostMapping("/voice-data/purge")
    public VoiceDataPurgeResponse purge(@PathVariable String playerUuid, @RequestBody VoiceDataRequest body,
                                        HttpServletRequest request) {
        return VoiceClipProtoMapper.toPurge(voiceData.purge(RequestUtil.getRequestServer(request),
            RequestUtil.requireSessionEmail(request), playerUuid, body.getReason()));
    }

    @GetMapping("/voice-exempt")
    public VoiceExemptResponse exempt(@PathVariable String playerUuid) {
        return VoiceExemptResponse.newBuilder().setExempt(exemptions.exempt(playerUuid)).build();
    }

    @PutMapping("/voice-exempt")
    public VoiceExemptResponse setExempt(@PathVariable String playerUuid, @RequestBody SetVoiceExemptRequest body,
                                         HttpServletRequest request) {
        return VoiceExemptResponse.newBuilder().setExempt(exemptions.set(RequestUtil.getRequestServer(request),
            RequestUtil.requireSessionEmail(request), playerUuid, body.getExempt(), body.getReason())).build();
    }
}
