package gg.modl.backend.punishment.type;

import gg.modl.backend.server.data.Server;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PunishmentTypeService {
    private final PunishmentTypeCatalog catalog;

    public List<PunishmentType> getPunishmentTypes(Server server) {
        return catalog.snapshot().types();
    }

    public Optional<PunishmentType> getPunishmentTypeByOrdinal(Server server, int ordinal) {
        return catalog.snapshot().find(ordinal);
    }

    public String getPunishmentTypeName(Server server, int ordinal) {
        return catalog.snapshot().nameOf(ordinal);
    }

    public boolean isAppealable(Server server, int ordinal) {
        return catalog.snapshot().isAppealable(ordinal);
    }
}
