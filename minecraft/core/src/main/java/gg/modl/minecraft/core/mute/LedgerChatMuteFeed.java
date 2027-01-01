package gg.modl.minecraft.core.mute;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.Function;

public final class LedgerChatMuteFeed implements MuteTransitionListener {
    private final ChatMuteRoster roster;
    private final Function<UUID, @Nullable MuteLedger> ledgers;

    public LedgerChatMuteFeed(ChatMuteRoster roster, Function<UUID, @Nullable MuteLedger> ledgers) {
        this.roster = roster;
        this.ledgers = ledgers;
    }

    @Override
    public synchronized void onMuteTransition(MuteTransition transition) {
        if (transition.getSlot() != MuteSlot.CHAT) return;
        UUID player = transition.getPlayer();
        MuteLedger ledger = ledgers.apply(player);
        SimplePunishment current = ledger == null ? null : ledger.held(MuteSlot.CHAT);
        if (current == null) roster.unmute(player);
        else roster.mute(player, current);
    }
}
