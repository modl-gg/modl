package gg.modl.backend.punishment.controller;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.punishment.dto.response.AppealEligibility;
import gg.modl.backend.punishment.service.PunishmentQueryService;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.PublicPunishmentAppealInfoResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PUBLIC_PUNISHMENT)
@RequiredArgsConstructor
public class PublicPunishmentController {
    private static final String PUNISHMENT_NOT_STARTED = "PUNISHMENT_NOT_STARTED";

    private final PunishmentQueryService punishmentQueryService;

    @GetMapping("/{punishmentId}/appeal-info")
    public ResponseEntity<PublicPunishmentAppealInfoResponse> getAppealInfo(
        @PathVariable String punishmentId,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);

        AppealEligibility eligibility = punishmentQueryService.getPublicPunishmentWithAppealEligibility(server, punishmentId)
            .orElseThrow(() -> new ResourceNotFoundException("Punishment not found"));

        return switch (eligibility) {
            case AppealEligibility.NotStarted notStarted ->
                throw new ValidationException(notStarted.message(), PUNISHMENT_NOT_STARTED);
            case AppealEligibility.Eligible eligible ->
                ResponseEntity.ok(PublicPunishmentProtoMapper.toAppealInfo(eligible.info()));
        };
    }
}
