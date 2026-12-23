package gg.modl.minecraft.core.mute;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.SimplePunishment;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class MuteLedger {
    private final UUID player;
    private final MuteLedgers ledgers;
    private final Object lock = new Object();
    private final Map<String, SimplePunishment> mutes = new LinkedHashMap<>();
    private final Map<String, MuteExpiryClock.Ticket> expiries = new HashMap<>();
    private final Map<MuteSlot, SimplePunishment> holders = new EnumMap<>(MuteSlot.class);
    private final Set<String> everHeld = new HashSet<>();
    private final Map<String, Long> removedAt = new HashMap<>();
    private long revision;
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
        dropExpired();
        return held(slot);
    }

    public @Nullable SimplePunishment held(MuteSlot slot) {
        synchronized (lock) {
            return holders.get(slot);
        }
    }

    public MuteSnapshot active() {
        return new MuteSnapshot(chat(), voice());
    }

    public Snapshot snapshot() {
        synchronized (lock) {
            return new Snapshot(this, revision, Collections.unmodifiableList(new ArrayList<>(mutes.values())));
        }
    }

    public boolean holds(String punishmentId) {
        synchronized (lock) {
            return mutes.containsKey(punishmentId);
        }
    }

    public void apply(SimplePunishment punishment) {
        change(MuteTransition.Cause.ENDED, () -> {
            if (coversASlot(punishment)) put(punishment);
            else remove(punishment.getId());
        });
    }

    public void admit(Collection<SimplePunishment> admitted) {
        change(MuteTransition.Cause.ENDED, () -> {
            for (SimplePunishment punishment : admitted) {
                if (enforceable(punishment)) put(punishment);
            }
        });
    }

    public List<SimplePunishment> reconcile(Snapshot atRequest, Collection<SimplePunishment> delivered) {
        List<SimplePunishment> arriving = new ArrayList<>();
        change(MuteTransition.Cause.ENDED, () -> {
            boolean ours = atRequest.ledger == this;
            long requestedAt = ours ? atRequest.revision : -1;
            Map<String, SimplePunishment> requested = ours ? byId(atRequest.mutes) : Collections.<String, SimplePunishment>emptyMap();
            Map<String, SimplePunishment> answered = byId(delivered);
            for (String id : requested.keySet()) {
                if (!answered.containsKey(id) && unchangedSince(requested, id)) remove(id);
            }
            for (SimplePunishment punishment : answered.values()) {
                String id = punishment.getId();
                if (requested.containsKey(id)) {
                    if (!unchangedSince(requested, id)) continue;
                    if (enforceable(punishment)) put(punishment);
                    else remove(id);
                } else if (!mutes.containsKey(id) && !removedSince(id, requestedAt) && enforceable(punishment)) {
                    if (!everHeld.contains(id)) arriving.add(punishment);
                    put(punishment);
                }
            }
        });
        return arriving;
    }

    public void end(String punishmentId) {
        change(MuteTransition.Cause.ENDED, () -> remove(punishmentId));
    }

    public void clearAll() {
        change(MuteTransition.Cause.ENDED, () -> {
            for (String id : new ArrayList<>(mutes.keySet())) remove(id);
        });
    }

    public void changeDuration(String punishmentId, @Nullable Long expiration) {
        change(MuteTransition.Cause.ENDED, () -> {
            SimplePunishment held = mutes.get(punishmentId);
            if (held != null) put(held.withExpiration(expiration));
        });
    }

    public void changeChannels(String punishmentId, boolean chat, boolean voice) {
        change(MuteTransition.Cause.ENDED, () -> {
            SimplePunishment held = mutes.get(punishmentId);
            if (held == null) return;
            SimplePunishment changed = held.withChannels(chat, voice);
            if (coversASlot(changed)) put(changed);
            else remove(punishmentId);
        });
    }

    public void close() {
        change(MuteTransition.Cause.CLOSED, () -> {
            for (String id : new ArrayList<>(mutes.keySet())) remove(id);
            closed = true;
        });
    }

    void expire(SimplePunishment expired) {
        change(MuteTransition.Cause.EXPIRED, () -> {
            if (mutes.get(expired.getId()) == expired) remove(expired.getId());
        });
    }

    private void dropExpired() {
        change(MuteTransition.Cause.EXPIRED, () -> {
            for (SimplePunishment punishment : new ArrayList<>(mutes.values())) {
                if (punishment.isExpired()) remove(punishment.getId());
            }
        });
    }

    private void change(MuteTransition.Cause endingCause, Runnable mutation) {
        List<MuteTransition> transitions = new ArrayList<>(2);
        synchronized (lock) {
            if (closed) return;
            revision++;
            Map<MuteSlot, SimplePunishment> before = new EnumMap<>(MuteSlot.class);
            before.putAll(holders);
            mutation.run();
            resolveHolders();
            for (MuteSlot slot : MuteSlot.values()) {
                SimplePunishment from = before.get(slot);
                SimplePunishment to = holders.get(slot);
                if (from != to) transitions.add(new MuteTransition(player, slot, from, to, causeOf(from, to, endingCause)));
            }
        }
        ledgers.publish(transitions);
    }

    private void put(SimplePunishment punishment) {
        SimplePunishment previous = mutes.put(punishment.getId(), punishment);
        everHeld.add(punishment.getId());
        if (previous == punishment) return;
        cancelExpiry(punishment.getId());
        MuteExpiryClock.Ticket ticket = ledgers.clock().schedule(this, punishment);
        if (ticket != null) expiries.put(punishment.getId(), ticket);
    }

    private void remove(String punishmentId) {
        mutes.remove(punishmentId);
        removedAt.put(punishmentId, revision);
        cancelExpiry(punishmentId);
    }

    private void cancelExpiry(String punishmentId) {
        MuteExpiryClock.Ticket previous = expiries.remove(punishmentId);
        if (previous != null) previous.cancel();
    }

    private void resolveHolders() {
        holders.clear();
        for (MuteSlot slot : MuteSlot.values()) {
            SimplePunishment holder = null;
            for (SimplePunishment punishment : mutes.values()) {
                if (slot.heldBy(punishment) && !punishment.isExpired() && (holder == null || precedes(punishment, holder))) {
                    holder = punishment;
                }
            }
            if (holder != null) holders.put(slot, holder);
        }
    }

    private static boolean precedes(SimplePunishment candidate, SimplePunishment holder) {
        if (candidate.isStarted() != holder.isStarted()) return candidate.isStarted();
        long candidateIssued = issuedAt(candidate);
        long holderIssued = issuedAt(holder);
        if (candidateIssued != holderIssued) return candidateIssued < holderIssued;
        return candidate.getId().compareTo(holder.getId()) < 0;
    }

    private static long issuedAt(SimplePunishment punishment) {
        Long issuedAt = punishment.getIssuedAt();
        return issuedAt != null ? issuedAt : Long.MAX_VALUE;
    }

    private boolean removedSince(String id, long requestedAt) {
        Long removed = removedAt.get(id);
        return removed != null && removed > requestedAt;
    }

    private boolean unchangedSince(Map<String, SimplePunishment> requested, String id) {
        SimplePunishment held = mutes.get(id);
        return held != null && held == requested.get(id);
    }

    private static Map<String, SimplePunishment> byId(Collection<SimplePunishment> punishments) {
        Map<String, SimplePunishment> indexed = new LinkedHashMap<>();
        for (SimplePunishment punishment : punishments) indexed.put(punishment.getId(), punishment);
        return indexed;
    }

    private static boolean enforceable(SimplePunishment punishment) {
        return coversASlot(punishment) && !punishment.isExpired();
    }

    private static boolean coversASlot(SimplePunishment punishment) {
        for (MuteSlot slot : MuteSlot.values()) {
            if (slot.heldBy(punishment)) return true;
        }
        return false;
    }

    private static MuteTransition.Cause causeOf(@Nullable SimplePunishment from, @Nullable SimplePunishment to,
                                                MuteTransition.Cause endingCause) {
        if (to == null) return endingCause;
        return from != null && from.getId().equals(to.getId()) ? MuteTransition.Cause.CHANGED : MuteTransition.Cause.APPLIED;
    }

    public static final class Snapshot {
        public static final Snapshot NONE = new Snapshot(null, -1, Collections.<SimplePunishment>emptyList());

        private final @Nullable MuteLedger ledger;
        private final long revision;
        private final List<SimplePunishment> mutes;

        private Snapshot(@Nullable MuteLedger ledger, long revision, List<SimplePunishment> mutes) {
            this.ledger = ledger;
            this.revision = revision;
            this.mutes = mutes;
        }

        public List<SimplePunishment> mutes() {
            return mutes;
        }
    }

    int scheduledExpiries() {
        synchronized (lock) {
            return expiries.size();
        }
    }
}
