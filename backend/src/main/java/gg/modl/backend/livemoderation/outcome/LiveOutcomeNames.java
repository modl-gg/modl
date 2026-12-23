package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.settings.service.PunishmentTypeService;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class LiveOutcomeNames {
    private final PunishmentTypeService punishmentTypes;
    private final InstanceContext instanceContext;

    public LiveOutcomeNames(PunishmentTypeService punishmentTypes, InstanceContext instanceContext) {
        this.punishmentTypes = punishmentTypes;
        this.instanceContext = instanceContext;
    }

    public String nameOf(String outcomeTarget) {
        if (outcomeTarget.isEmpty() || !outcomeTarget.chars().allMatch(Character::isDigit) || outcomeTarget.length() > 9) {
            return outcomeTarget;
        }
        return punishmentTypes.getPunishmentTypeByOrdinal(instanceContext.instance(), Integer.parseInt(outcomeTarget))
            .flatMap(type -> Optional.ofNullable(type.getName()))
            .orElse(outcomeTarget);
    }
}
