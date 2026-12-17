package gg.modl.backend.player.dto.response;

import gg.modl.backend.ticket.dto.response.MinecraftReportView;
import java.util.List;

public record PlayerReportsResult(List<MinecraftReportView> reports) {
}
