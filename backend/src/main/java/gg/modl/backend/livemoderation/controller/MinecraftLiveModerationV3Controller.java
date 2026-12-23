package gg.modl.backend.livemoderation.controller;

import static gg.modl.backend.infrastructure.proto.ProtoValidationSupport.optionalString;

import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.livemoderation.rules.CompiledRules;
import gg.modl.backend.livemoderation.rules.LiveRuleTester;
import gg.modl.backend.livemoderation.settings.LiveRulesProtos;
import gg.modl.backend.livemoderation.watch.WatchRequest;
import gg.modl.backend.livemoderation.watch.WatchService;
import gg.modl.backend.role.service.MinecraftIssuer;
import gg.modl.proto.modl.v1.LiveRuleSet;
import gg.modl.proto.modl.v1.LiveWatchEntry;
import gg.modl.proto.modl.v1.WatchPlayerRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

@RestController
@RequiredArgsConstructor
public class MinecraftLiveModerationV3Controller {
    static final String RULES_PATH = RESTMappingV3.PREFIX_MINECRAFT + "/live-moderation/rules";
    static final String WATCH_PATH = RESTMappingV3.PREFIX_MINECRAFT + "/players/{uuid}/watch";

    private final LiveRuleTester rules;
    private final WatchService watchService;

    @GetMapping(value = RULES_PATH, produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    public @Nullable ResponseEntity<LiveRuleSet> rules(WebRequest request) {
        CompiledRules current = rules.current();
        String etag = "\"" + current.revision() + "\"";
        if (request.checkNotModified(etag)) {
            return null;
        }
        return ResponseEntity.ok()
            .eTag(etag)
            .cacheControl(CacheControl.noCache())
            .body(LiveRuleSet.newBuilder()
                .setRevision(current.revision())
                .setRules(LiveRulesProtos.toProto(current.document()))
                .build());
    }

    @PostMapping(value = WATCH_PATH, consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE)
    public LiveWatchEntry watch(@PathVariable String uuid, @RequestBody @Valid WatchPlayerRequest body, HttpServletRequest request) {
        MinecraftIssuer issuer = MinecraftIssuer.of(optionalString(body.hasIssuerId(), body.getIssuerId()), body.getConsole());
        return PanelLiveWatchController.toProto(watchService.addFromMinecraft(RequestUtil.getRequestServer(request), issuer, uuid,
            new WatchRequest(body.getHours(), body.getReason())));
    }
}
