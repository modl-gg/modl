package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class EnforcedPunishmentChoice {
    private EnforcedPunishmentChoice() {
    }

    static List<Punishment> select(List<Punishment> punishments, PlayerStatusCalculator statusCalculator) {
        List<Punishment> chosen = new ArrayList<>();
        Map<ResolvedCategory, Punishment> chosenByCategory = new EnumMap<>(ResolvedCategory.class);
        for (Punishment punishment : punishments) {
            if (isUndeliveredKick(punishment)) {
                chosen.add(punishment);
            } else if (isEnforcedInForce(punishment, statusCalculator)) {
                chosenByCategory.merge(statusCalculator.getEffectiveCategory(punishment), punishment,
                    EnforcedPunishmentChoice::preferred);
            }
        }
        chosen.addAll(chosenByCategory.values());
        return chosen;
    }

    private static boolean isUndeliveredKick(Punishment punishment) {
        return punishment.getTypeOrdinal() == Punishment.KICK_TYPE_ORDINAL
            && punishment.getStarted() == null
            && !punishment.hasEndedEnforcement();
    }

    private static boolean isEnforcedInForce(Punishment punishment, PlayerStatusCalculator statusCalculator) {
        return punishment.getTypeOrdinal() != Punishment.KICK_TYPE_ORDINAL
            && statusCalculator.getEffectiveCategory(punishment).isEnforced()
            && statusCalculator.isPunishmentActive(punishment);
    }

    private static Punishment preferred(Punishment current, Punishment candidate) {
        boolean currentStarted = current.getStarted() != null;
        boolean candidateStarted = candidate.getStarted() != null;
        if (currentStarted != candidateStarted) {
            return candidateStarted ? candidate : current;
        }
        return candidate.getIssued().isBefore(current.getIssued()) ? candidate : current;
    }
}
