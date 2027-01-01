package gg.modl.backend.player.dto.response;

import gg.modl.backend.punishment.dto.response.PunishmentResponse;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record PlayerPunishmentsPage(List<PunishmentResponse> punishments, @Nullable String nextCursor) {
}
