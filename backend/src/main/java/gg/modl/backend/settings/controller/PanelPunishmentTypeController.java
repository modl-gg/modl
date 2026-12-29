package gg.modl.backend.settings.controller;

import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.validation.BeanValidationRunner;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.punishment.type.PunishmentDefaultSettings;
import gg.modl.backend.punishment.type.PunishmentDefaultSettingsService;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.punishment.type.PunishmentTypeEditor;
import gg.modl.backend.punishment.type.PunishmentTypeService;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.proto.modl.v1.PanelPunishmentTypesResponse;
import gg.modl.proto.modl.v1.PanelResource;
import gg.modl.proto.modl.v1.PatchPunishmentDefaultSettingsRequest;
import gg.modl.proto.modl.v1.PunishmentDefaultSettingsEnvelope;
import gg.modl.proto.modl.v1.PunishmentTypeRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_SETTINGS + "/punishment-types")
@RequiresPanelPermission(rule = PanelAccessRule.PUNISHMENT_TYPE_ACCESS)
@RequiredArgsConstructor
public class PanelPunishmentTypeController {
    private final PunishmentTypeService punishmentTypeService;
    private final PunishmentTypeEditor punishmentTypeEditor;
    private final PunishmentDefaultSettingsService punishmentDefaultSettingsService;
    private final RealtimeEventPublisher realtimeEventPublisher;
    private final BeanValidationRunner validationRunner;

    @GetMapping
    public PanelPunishmentTypesResponse getPunishmentTypes(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        List<PunishmentType> types = punishmentTypeService.getPunishmentTypes(server);
        return PanelSettingsProtoMapper.toPunishmentTypesResponse(types, punishmentDefaultSettingsService::startsSilent);
    }

    @GetMapping("/defaults")
    public PunishmentDefaultSettingsEnvelope getPunishmentDefaults() {
        return PanelSettingsProtoMapper.toPunishmentDefaultSettingsEnvelope(punishmentDefaultSettingsService.versioned());
    }

    @PatchMapping("/defaults")
    public PunishmentDefaultSettingsEnvelope patchPunishmentDefaults(
        @RequestBody PatchPunishmentDefaultSettingsRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        VersionedSettings<PunishmentDefaultSettings> updated = punishmentDefaultSettingsService.replace(
            server,
            RequestUtil.requireSessionEmail(request),
            body.getExpectedVersion(),
            PanelSettingsProtoMapper.fromPunishmentDefaultSettings(body.getSettings())
        );
        invalidatePunishmentTypes(server, null);
        return PanelSettingsProtoMapper.toPunishmentDefaultSettingsEnvelope(updated);
    }

    @PatchMapping("/{ordinal}")
    public gg.modl.proto.modl.v1.PunishmentType updatePunishmentType(
        @PathVariable int ordinal,
        @RequestBody PunishmentTypeRequest requestBody,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        PunishmentType updatedType = PanelSettingsProtoMapper.fromPunishmentTypeRequest(requestBody);
        validationRunner.validate(updatedType);

        PunishmentType result = punishmentTypeEditor.updatePunishmentType(server, RequestUtil.getSessionEmail(request), ordinal,
            updatedType);
        invalidatePunishmentTypes(server, ordinal);
        return toProto(result);
    }

    @PostMapping
    public gg.modl.proto.modl.v1.PunishmentType createPunishmentType(
        @RequestBody PunishmentTypeRequest requestBody,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        PunishmentType newType = PanelSettingsProtoMapper.fromPunishmentTypeRequest(requestBody);
        validationRunner.validate(newType);
        PunishmentType created = punishmentTypeEditor.createPunishmentType(server, RequestUtil.getSessionEmail(request), newType);
        invalidatePunishmentTypes(server, created.getOrdinal());
        return toProto(created);
    }

    @DeleteMapping("/{ordinal}")
    public ResponseEntity<Void> deletePunishmentType(
        @PathVariable int ordinal,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        if (!punishmentTypeEditor.deletePunishmentType(server, RequestUtil.getSessionEmail(request), ordinal)) {
            throw PunishmentTypeEditor.notFound();
        }
        invalidatePunishmentTypes(server, ordinal);
        return ResponseEntity.noContent().build();
    }

    private gg.modl.proto.modl.v1.PunishmentType toProto(PunishmentType type) {
        return PanelSettingsProtoMapper.toPunishmentType(type, punishmentDefaultSettingsService.startsSilent(type));
    }

    private void invalidatePunishmentTypes(Server server, @Nullable Integer ordinal) {
        realtimeEventPublisher.invalidatePanel(
            server,
            PanelResource.PANEL_RESOURCE_PUNISHMENT_TYPES,
            ordinal != null ? String.valueOf(ordinal) : null
        );
    }

}
