package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.mute.MuteLedger;
import gg.modl.minecraft.core.mute.MuteTransition;
import gg.modl.minecraft.core.mute.MuteTransitionListener;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.Function;

public final class LedgerVoiceRosterFeed implements MuteTransitionListener {
    private final VoiceMuteRoster roster;
    private final Function<UUID, @Nullable MuteLedger> ledgers;

    public LedgerVoiceRosterFeed(VoiceMuteRoster roster, Function<UUID, @Nullable MuteLedger> ledgers) {
        this.roster = roster;
        this.ledgers = ledgers;
    }

    @Override
    public synchronized void onMuteTransition(MuteTransition transition) {
        if (transition.getSlot() != MuteSlot.VOICE) return;
        UUID player = transition.getPlayer();
        MuteLedger ledger = ledgers.apply(player);
        SimplePunishment current = ledger == null ? null : ledger.held(MuteSlot.VOICE);
        if (current == null || !current.mutesVoice()) {
            roster.unmute(player);
            return;
        }
        Long expiration = current.getExpiration();
        roster.mute(player, expiration == null ? VoiceMuteRoster.PERMANENT : expiration);
    }
}
