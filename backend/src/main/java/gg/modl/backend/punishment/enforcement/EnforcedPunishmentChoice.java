package gg.modl.backend.punishment.enforcement;

import gg.modl.backend.punishment.data.MuteChannels;
import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.ResolvedCategory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public final class EnforcedPunishmentChoice {
    private static final Comparator<Punishment> HOLDER_ORDER = Comparator
        .comparing((Punishment punishment) -> punishment.getStarted() == null)
        .thenComparing(Punishment::getIssued)
        .thenComparing(Punishment::getId);

    private EnforcedPunishmentChoice() {
    }

    public static List<Enforced> select(List<Punishment> punishments, PlayerStatusCalculator statusCalculator,
                                 MuteChannelResolver channels, @Nullable Instant sessionStart) {
        List<Punishment> kicks = new ArrayList<>();
        List<Punishment> inForce = new ArrayList<>();
        for (Punishment punishment : punishments) {
            if (isUndeliveredKick(punishment, sessionStart)) {
                kicks.add(punishment);
            } else if (isEnforcedInForce(punishment, statusCalculator)) {
                inForce.add(punishment);
            }
        }
        inForce.sort(HOLDER_ORDER);
        Map<EnforcementSlot, Punishment> holders = new EnumMap<>(EnforcementSlot.class);
        for (Punishment punishment : inForce) {
            for (EnforcementSlot slot : channels.enforcedSlots(punishment)) {
                holders.putIfAbsent(slot, punishment);
            }
        }
        Set<Punishment> delivered = new LinkedHashSet<>(holders.values());
        for (Punishment punishment : inForce) {
            if (punishment.getStarted() != null
                && statusCalculator.getEffectiveCategory(punishment) == ResolvedCategory.MUTE
                && channels.takesEffect(punishment)) {
                delivered.add(punishment);
            }
        }
        List<Enforced> chosen = new ArrayList<>();
        kicks.forEach(kick -> chosen.add(new Enforced(kick, MuteChannels.NONE, Set.of())));
        for (Punishment punishment : delivered) {
            chosen.add(new Enforced(punishment, channels.enforced(punishment), slotsHeldBy(punishment, holders)));
        }
        return chosen;
    }

    private static Set<EnforcementSlot> slotsHeldBy(Punishment punishment, Map<EnforcementSlot, Punishment> holders) {
        Set<EnforcementSlot> held = EnumSet.noneOf(EnforcementSlot.class);
        holders.forEach((slot, holder) -> {
            if (holder == punishment) {
                held.add(slot);
            }
        });
        return Set.copyOf(held);
    }

    private static boolean isUndeliveredKick(Punishment punishment, @Nullable Instant sessionStart) {
        return punishment.getTypeOrdinal() == Punishment.KICK_TYPE_ORDINAL
            && punishment.getStarted() == null
            && !punishment.hasEndedEnforcement()
            && sessionStart != null
            && !punishment.getIssued().isBefore(sessionStart);
    }

    private static boolean isEnforcedInForce(Punishment punishment, PlayerStatusCalculator statusCalculator) {
        return punishment.getTypeOrdinal() != Punishment.KICK_TYPE_ORDINAL
            && statusCalculator.getEffectiveCategory(punishment).isEnforced()
            && statusCalculator.isPunishmentActive(punishment);
    }

    public record Enforced(Punishment punishment, MuteChannels channels, Set<EnforcementSlot> slots) {
        public boolean holds(EnforcementSlot slot) {
            return slots.contains(slot);
        }

        public boolean isMute() {
            return channels.any();
        }
    }
}
