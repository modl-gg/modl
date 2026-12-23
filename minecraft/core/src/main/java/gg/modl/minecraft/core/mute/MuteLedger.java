package gg.modl.minecraft.core.mute;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MuteLedger {
    private final UUID player;
    private final MuteLedgers ledgers;
    private final Object lock = new Object();
    private final Map<MuteSlot, SimplePunishment> held = new EnumMap<>(MuteSlot.class);
    private final Map<MuteSlot, MuteExpiryClock.Ticket> expiries = new EnumMap<>(MuteSlot.class);
    private boolean closed;

    MuteLedger(UUID player, MuteLedgers ledgers) {
        this.player = player;
        this.ledgers = ledgers;
    }

    public @Nullable SimplePunishment chat() {
        return current(MuteSlot.CHAT);
    }

    public @Nullable SimplePunishment voice() {
        return current(MuteSlot.VOICE);
    }

    public boolean isChatMuted() {
        return chat() != null;
    }

    public @Nullable SimplePunishment current(MuteSlot slot) {
        SimplePunishment holder = held(slot);
        if (holder == null || !holder.isExpired()) return holder;
        expire(slot, holder);
        return null;
    }

    public @Nullable SimplePunishment held(MuteSlot slot) {
        synchronized (lock) {
            return held.get(slot);
        }
    }

    public MuteSnapshot active() {
        return new MuteSnapshot(chat(), voice());
    }

    public MuteSnapshot snapshot() {
        synchronized (lock) {
            return new MuteSnapshot(held.get(MuteSlot.CHAT), held.get(MuteSlot.VOICE));
        }
    }

    public boolean holds(String punishmentId) {
        synchronized (lock) {
            for (SimplePunishment holder : held.values()) {
                if (punishmentId.equals(holder.getId())) return true;
            }
            return false;
        }
    }

    public void apply(SimplePunishment punishment) {
        List<MuteTransition> transitions = new ArrayList<>(2);
        synchronized (lock) {
            for (MuteSlot slot : MuteSlot.values()) {
                SimplePunishment holder = held.get(slot);
                if (slot.heldBy(punishment)) {
                    set(slot, punishment, holder != null && sameId(holder, punishment)
                            ? MuteTransition.Cause.CHANGED : MuteTransition.Cause.APPLIED, transitions);
                } else if (holder != null && sameId(holder, punishment)) {
                    set(slot, null, MuteTransition.Cause.ENDED, transitions);
                }
            }
        }
        ledgers.publish(transitions);
    }

    public void admit(MuteSnapshot admitted) {
        List<MuteTransition> transitions = new ArrayList<>(2);
        synchronized (lock) {
            for (MuteSlot slot : MuteSlot.values()) {
                SimplePunishment to = admitted.in(slot);
                if (to != null) set(slot, to, MuteTransition.Cause.APPLIED, transitions);
            }
        }
        ledgers.publish(transitions);
    }

    public boolean replaceIfStill(MuteSlot slot, @Nullable SimplePunishment expected, @Nullable SimplePunishment replacement) {
        List<MuteTransition> transitions = new ArrayList<>(1);
        boolean replaced;
        synchronized (lock) {
            replaced = held.get(slot) == expected;
            if (replaced) set(slot, replacement, causeOf(expected, replacement), transitions);
        }
        ledgers.publish(transitions);
        return replaced;
    }

    public void replaceIfStill(MuteSnapshot expected, MuteSnapshot replacement) {
        for (MuteSlot slot : MuteSlot.values()) replaceIfStill(slot, expected.in(slot), replacement.in(slot));
    }

    public void end(String punishmentId) {
        List<MuteTransition> transitions = new ArrayList<>(2);
        synchronized (lock) {
            for (MuteSlot slot : MuteSlot.values()) {
                SimplePunishment holder = held.get(slot);
                if (holder != null && punishmentId.equals(holder.getId())) {
                    set(slot, null, MuteTransition.Cause.ENDED, transitions);
                }
            }
        }
        ledgers.publish(transitions);
    }

    public void clear(MuteSlot slot) {
        List<MuteTransition> transitions = new ArrayList<>(1);
        synchronized (lock) {
            set(slot, null, MuteTransition.Cause.ENDED, transitions);
        }
        ledgers.publish(transitions);
    }

    public void clearAll() {
        for (MuteSlot slot : MuteSlot.values()) clear(slot);
    }

    public void changeDuration(String punishmentId, @Nullable Long expiration) {
        List<MuteTransition> transitions = new ArrayList<>(2);
        synchronized (lock) {
            for (MuteSlot slot : MuteSlot.values()) {
                SimplePunishment holder = held.get(slot);
                if (holder != null && punishmentId.equals(holder.getId())) {
                    set(slot, holder.withExpiration(expiration), MuteTransition.Cause.CHANGED, transitions);
                }
            }
        }
        ledgers.publish(transitions);
    }

    public void close() {
        synchronized (lock) {
            closed = true;
            for (MuteExpiryClock.Ticket ticket : expiries.values()) ticket.cancel();
            expiries.clear();
        }
    }

    void expire(MuteSlot slot, SimplePunishment expired) {
        List<MuteTransition> transitions = new ArrayList<>(1);
        synchronized (lock) {
            if (held.get(slot) == expired) set(slot, null, MuteTransition.Cause.EXPIRED, transitions);
        }
        ledgers.publish(transitions);
    }

    private void set(MuteSlot slot, @Nullable SimplePunishment to, MuteTransition.Cause cause, List<MuteTransition> transitions) {
        SimplePunishment from = held.get(slot);
        if (from == to) return;
        if (to == null) held.remove(slot);
        else held.put(slot, to);
        MuteExpiryClock.Ticket previous = expiries.remove(slot);
        if (previous != null) previous.cancel();
        if (to != null && !closed) {
            MuteExpiryClock.Ticket ticket = ledgers.clock().schedule(this, slot, to);
            if (ticket != null) expiries.put(slot, ticket);
        }
        transitions.add(new MuteTransition(player, slot, from, to, cause));
    }

    private static MuteTransition.Cause causeOf(@Nullable SimplePunishment from, @Nullable SimplePunishment to) {
        if (to == null) return MuteTransition.Cause.ENDED;
        return from != null && sameId(from, to) ? MuteTransition.Cause.CHANGED : MuteTransition.Cause.APPLIED;
    }

    private static boolean sameId(SimplePunishment left, SimplePunishment right) {
        return left.getId().equals(right.getId());
    }

    List<MuteSlot> scheduledSlots() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(expiries.keySet()));
        }
    }
}
