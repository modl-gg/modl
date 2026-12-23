package gg.modl.backend.settings.controller;

import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.service.PunishmentTypeService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.MINECRAFT_PUNISHMENTS)
@RequiredArgsConstructor
public class MinecraftPunishmentTypeController {
    private final PunishmentTypeService punishmentTypeService;

    @GetMapping("/types")
    public MinecraftPunishmentTypesJson getPunishmentTypes(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        List<MinecraftPunishmentTypeJson> types = punishmentTypeService.getPunishmentTypes(server).stream()
            .map(MinecraftPunishmentTypeJson::of)
            .toList();
        return new MinecraftPunishmentTypesJson(HttpStatus.OK.value(), types);
    }
}
