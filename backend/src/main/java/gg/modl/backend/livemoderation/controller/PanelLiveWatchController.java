package gg.modl.backend.livemoderation.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.livemoderation.watch.WatchEntry;
import gg.modl.backend.livemoderation.watch.WatchRequest;
import gg.modl.backend.livemoderation.watch.WatchService;
import gg.modl.backend.punishment.view.IssuerNameResolver;
import gg.modl.backend.punishment.view.PunishmentIssuer;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.voice.settings.LiveVoiceActivity;
import gg.modl.proto.modl.v1.LiveWatchEntry;
import gg.modl.proto.modl.v1.LiveWatchListResponse;
import gg.modl.proto.modl.v1.WatchPlayerRequest;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_LIVE_WATCH)
@RequiresPanelPermission(PermissionService.VOICE_WATCH)
@RequiredArgsConstructor
public class PanelLiveWatchController {
    private final WatchService watchService;
    private final IssuerNameResolver issuerNames;
    private final LiveVoiceActivity liveVoice;

    @GetMapping
    public LiveWatchListResponse list() {
        LiveWatchListResponse.Builder response = LiveWatchListResponse.newBuilder().setVoiceActive(liveVoice.active());
        watchService.list().forEach(entry -> response.addEntries(toProto(entry)));
        return response.build();
    }

    @PostMapping("/{uuid}")
    public LiveWatchEntry add(@PathVariable String uuid, @RequestBody WatchPlayerRequest body, HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        PunishmentIssuer staff = issuerNames.panelIssuer(server, RequestUtil.requireSessionEmail(request));
        return toProto(watchService.addFromPanel(server, staff, uuid, new WatchRequest(body.getHours(), body.getReason())));
    }

    @DeleteMapping("/{uuid}")
    public ResponseEntity<Void> remove(@PathVariable String uuid, HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        watchService.remove(server, issuerNames.panelIssuer(server, RequestUtil.requireSessionEmail(request)).name(), uuid);
        return ResponseEntity.noContent().build();
    }

    static LiveWatchEntry toProto(WatchEntry entry) {
        return LiveWatchEntry.newBuilder()
            .setMinecraftUuid(entry.minecraftUuid())
            .setUsername(entry.username())
            .setReason(entry.reason())
            .setAddedBy(entry.addedBy())
            .setExpiresAt(toTimestamp(entry.expiresAt()))
            .build();
    }
}
