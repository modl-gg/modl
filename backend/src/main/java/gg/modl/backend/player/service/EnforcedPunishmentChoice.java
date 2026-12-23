package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

final class EnforcedPunishmentChoice {
    private EnforcedPunishmentChoice() {
    }

    static List<Enforced> select(List<Punishment> punishments, PlayerStatusCalculator statusCalculator,
                                 Function<Punishment, MuteChannels> channels) {
        List<Punishment> kicks = new ArrayList<>();
        Map<EnforcementSlot, Punishment> chosenBySlot = new EnumMap<>(EnforcementSlot.class);
        for (Punishment punishment : punishments) {
            if (isUndeliveredKick(punishment)) {
                kicks.add(punishment);
            } else if (isEnforcedInForce(punishment, statusCalculator)) {
                for (EnforcementSlot slot : slotsOf(punishment, statusCalculator, channels)) {
                    chosenBySlot.merge(slot, punishment, EnforcedPunishmentChoice::preferred);
                }
            }
        }
        List<Enforced> chosen = new ArrayList<>();
        kicks.forEach(kick -> chosen.add(new Enforced(kick, Set.of())));
        chosenBySlot.forEach((slot, punishment) -> {
            int index = indexOf(chosen, punishment);
            if (index < 0) {
                chosen.add(new Enforced(punishment, Set.of(slot)));
            } else {
                chosen.set(index, chosen.get(index).with(slot));
            }
        });
        return chosen;
    }

    private static int indexOf(List<Enforced> chosen, Punishment punishment) {
        for (int index = 0; index < chosen.size(); index++) {
            if (chosen.get(index).punishment() == punishment) {
                return index;
            }
        }
        return -1;
    }

    private static List<EnforcementSlot> slotsOf(Punishment punishment, PlayerStatusCalculator statusCalculator,
                                                 Function<Punishment, MuteChannels> channels) {
        ResolvedCategory category = statusCalculator.getEffectiveCategory(punishment);
        if (category == ResolvedCategory.BAN) {
            return List.of(EnforcementSlot.BAN);
        }
        MuteChannels muted = channels.apply(punishment);
        List<EnforcementSlot> slots = new ArrayList<>(2);
        if (muted.chat()) {
            slots.add(EnforcementSlot.CHAT_MUTE);
        }
        if (muted.voice()) {
            slots.add(EnforcementSlot.VOICE_MUTE);
        }
        return slots;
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

    record Enforced(Punishment punishment, Set<EnforcementSlot> slots) {
        boolean holds(EnforcementSlot slot) {
            return slots.contains(slot);
        }

        Enforced with(EnforcementSlot slot) {
            Set<EnforcementSlot> widened = EnumSet.noneOf(EnforcementSlot.class);
            widened.addAll(slots);
            widened.add(slot);
            return new Enforced(punishment, Set.copyOf(widened));
        }

        MuteChannels deliveredChannels() {
            return new MuteChannels(holds(EnforcementSlot.CHAT_MUTE), holds(EnforcementSlot.VOICE_MUTE));
        }

        boolean isMute() {
            return holds(EnforcementSlot.CHAT_MUTE) || holds(EnforcementSlot.VOICE_MUTE);
        }
    }
}
