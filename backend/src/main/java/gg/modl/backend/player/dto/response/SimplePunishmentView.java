package gg.modl.backend.player.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import gg.modl.backend.player.data.punishment.MuteChannels;
import org.jspecify.annotations.Nullable;
import java.util.List;

public record SimplePunishmentView(
    String id,
    String type,
    String category,
    int typeOrdinal,
    int ordinal,
    boolean started,
    @Nullable Long expiration,
    @Nullable String description,
    String issuerName,
    long issuedAt,
    @Nullable String playerDescription,
    List<Modification> modifications,
    boolean silent,
    @JsonIgnore @Nullable MuteChannels channels,
    @JsonIgnore boolean ended
) {
    public record Modification(
        String type,
        @Nullable Long timestamp,
        long effectiveDuration,
        String issuerName
    ) {
    }
}
