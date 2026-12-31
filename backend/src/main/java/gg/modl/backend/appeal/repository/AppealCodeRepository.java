package gg.modl.backend.appeal.repository;

import gg.modl.backend.appeal.data.AppealCode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AppealCodeRepository {
    Optional<AppealCode> findValid(String punishmentId, Instant now);

    List<AppealCode> findValidOfPlayer(String playerUuid, Instant now);

    void replace(AppealCode code);

    void useUp(String punishmentId);
}
