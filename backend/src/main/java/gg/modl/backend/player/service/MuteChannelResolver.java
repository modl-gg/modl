package gg.modl.backend.player.service;

import gg.modl.backend.player.data.punishment.MuteChannels;
import gg.modl.backend.player.data.punishment.MuteStanding;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.ResolvedCategory;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.data.VoiceScope;
import java.util.Optional;
import java.util.Set;

public final class MuteChannelResolver {
    private final PlayerStatusCalculator statusCalculator;
    private final PunishmentTypeLookup types;
    private final boolean voiceMutesEnforced;

    MuteChannelResolver(PlayerStatusCalculator statusCalculator, PunishmentTypeLookup types, boolean voiceMutesEnforced) {
        this.statusCalculator = statusCalculator;
        this.types = types;
        this.voiceMutesEnforced = voiceMutesEnforced;
    }

    public PunishmentTypeLookup types() {
        return types;
    }

    public MuteChannels enforced(Punishment punishment) {
        return covered(punishment).enforcedWhen(voiceMutesEnforced);
    }

    public boolean takesEffect(Punishment punishment) {
        return !isMute(punishment) || enforced(punishment).any();
    }

    public MuteStanding standing(Punishment punishment) {
        return new MuteStanding(enforced(punishment), offersVoiceChoice(punishment) ? covered(punishment).voice() : null);
    }

    private boolean offersVoiceChoice(Punishment punishment) {
        PunishmentType type = types.live(punishment.getTypeOrdinal());
        return isMute(punishment) && type != null && type.offersVoiceToggle();
    }

    Set<EnforcementSlot> queueSlots(Punishment punishment) {
        return EnforcementSlot.heldBy(statusCalculator.getEffectiveCategory(punishment), covered(punishment));
    }

    Set<EnforcementSlot> enforcedSlots(Punishment punishment) {
        return EnforcementSlot.heldBy(statusCalculator.getEffectiveCategory(punishment), enforced(punishment));
    }

    private MuteChannels covered(Punishment punishment) {
        if (!isMute(punishment)) {
            return MuteChannels.NONE;
        }
        return MuteChannels.covered(scopeOf(punishment), punishment.data().voiceMuteOverride());
    }

    private VoiceScope scopeOf(Punishment punishment) {
        PunishmentType type = types.live(punishment.getTypeOrdinal());
        return Optional.ofNullable(type).flatMap(PunishmentType::mutingVoiceScope)
            .or(() -> punishment.data().issuedVoiceScope())
            .orElse(VoiceScope.DEFAULT);
    }

    private boolean isMute(Punishment punishment) {
        return statusCalculator.getEffectiveCategory(punishment) == ResolvedCategory.MUTE;
    }
}
