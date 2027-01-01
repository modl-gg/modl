package gg.modl.minecraft.core.chat.verdict;

import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

public final class ProxyChatVerdicts {
    static final int MAX_PENDING_PER_CHANNEL = 64;
    static final int SHORTEST_SERVER_TRUNCATION = 100;
    static final long DENIAL_LIFETIME_NANOS = TimeUnit.SECONDS.toNanos(60);

    private final LongSupplier nanoClock;
    private final Map<UUID, PendingDenials> players = new ConcurrentHashMap<>();
    private final Deque<Expiry> expiries = new ArrayDeque<>();

    public ProxyChatVerdicts() {
        this(System::nanoTime);
    }

    ProxyChatVerdicts(LongSupplier nanoClock) {
        this.nanoClock = nanoClock;
    }

    public void recordPayload(UUID connectionPlayer, byte[] payload) {
        ProxyVerdictMessage.denialIn(connectionPlayer, payload)
                .ifPresent(denial -> deny(connectionPlayer, denial.channel(), denial.deniedText()));
    }

    void deny(UUID player, ProxyVerdictChannel channel, @Nullable String text) {
        long now = nanoClock.getAsLong();
        PendingDenials denials = players.compute(player, (ignored, pending) -> {
            PendingDenials current = pending == null ? new PendingDenials() : pending;
            current.add(channel, text, now);
            return current;
        });
        if (denials.claimExpiry()) schedule(new Expiry(player, denials, now));
        sweepDue(now);
    }

    int trackedPlayers() {
        return players.size();
    }

    int scheduledExpiries() {
        synchronized (expiries) {
            return expiries.size();
        }
    }

    private void sweepDue(long now) {
        for (Expiry due = takeDue(now); due != null; due = takeDue(now)) {
            Expiry next = due.sweep(now);
            if (next != null) schedule(next);
        }
    }

    private void schedule(Expiry expiry) {
        synchronized (expiries) {
            expiries.addLast(expiry);
        }
    }

    private @Nullable Expiry takeDue(long now) {
        synchronized (expiries) {
            Expiry head = expiries.peekFirst();
            return head != null && head.dueAt(now) ? expiries.pollFirst() : null;
        }
    }

    public boolean consumeDenial(UUID player, ProxyVerdictChannel channel, String eventText) {
        PendingDenials pending = players.get(player);
        if (pending == null) return false;
        long now = nanoClock.getAsLong();
        if (pending.consume(channel, eventText, now)) return true;
        return channel == ProxyVerdictChannel.COMMAND && eventText.startsWith("/")
                && pending.consume(ProxyVerdictChannel.CHAT, eventText, now);
    }

    public void forget(UUID player) {
        players.remove(player);
    }

    public void clear() {
        players.clear();
        synchronized (expiries) {
            expiries.clear();
        }
    }

    private static String significantText(String text) {
        StringBuilder significant = new StringBuilder(text.length());
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (Character.isWhitespace(character) || Character.isSpaceChar(character) || Character.isISOControl(character)) {
                continue;
            }
            if (significant.length() == 0 && character == '/') continue;
            significant.append(character);
        }
        return significant.toString();
    }

    private static String lineReadByOldServers(ProxyVerdictChannel channel, String text) {
        String line = channel == ProxyVerdictChannel.COMMAND ? "/" + text : text;
        if (line.length() <= SHORTEST_SERVER_TRUNCATION) return line;
        String cut = line.substring(0, SHORTEST_SERVER_TRUNCATION);
        int last = cut.length() - 1;
        return Character.isHighSurrogate(cut.charAt(last)) ? cut.substring(0, last) + "?" : cut;
    }

    private final class Expiry {
        private final UUID player;
        private final PendingDenials denials;
        private final long scheduledAtNanos;

        private Expiry(UUID player, PendingDenials denials, long scheduledAtNanos) {
            this.player = player;
            this.denials = denials;
            this.scheduledAtNanos = scheduledAtNanos;
        }

        private boolean dueAt(long now) {
            return now - scheduledAtNanos > DENIAL_LIFETIME_NANOS;
        }

        private @Nullable Expiry sweep(long now) {
            PendingDenials kept = players.computeIfPresent(player, (ignored, current) ->
                    current == denials && current.allExpired(now) ? null : current);
            return kept == denials ? new Expiry(player, denials, now) : null;
        }
    }

    private static final class PendingDenials {
        private final Map<ProxyVerdictChannel, Deque<Denial>> byChannel = new EnumMap<>(ProxyVerdictChannel.class);
        private boolean expiryScheduled;

        private synchronized boolean claimExpiry() {
            if (expiryScheduled) return false;
            expiryScheduled = true;
            return true;
        }

        private synchronized void add(ProxyVerdictChannel channel, @Nullable String text, long now) {
            Deque<Denial> denials = byChannel.computeIfAbsent(channel, ignored -> new ArrayDeque<>());
            if (denials.size() >= MAX_PENDING_PER_CHANNEL) denials.pollFirst();
            denials.addLast(new Denial(channel, text, now));
        }

        private synchronized boolean consume(ProxyVerdictChannel channel, String eventText, long now) {
            Deque<Denial> denials = byChannel.get(channel);
            if (denials == null) return false;
            for (Iterator<Denial> iterator = denials.iterator(); iterator.hasNext(); ) {
                Denial denial = iterator.next();
                if (denial.expiredAt(now)) {
                    iterator.remove();
                } else if (denial.covers(eventText)) {
                    iterator.remove();
                    return true;
                }
            }
            return false;
        }

        private synchronized boolean allExpired(long now) {
            for (Iterator<Deque<Denial>> channels = byChannel.values().iterator(); channels.hasNext(); ) {
                Deque<Denial> denials = channels.next();
                denials.removeIf(denial -> denial.expiredAt(now));
                if (denials.isEmpty()) channels.remove();
            }
            return byChannel.isEmpty();
        }
    }

    private static final class Denial {
        private final @Nullable String significant;
        private final @Nullable String significantOnOldServers;
        private final int rawLength;
        private final long receivedAtNanos;

        private Denial(ProxyVerdictChannel channel, @Nullable String text, long receivedAtNanos) {
            this.significant = text == null ? null : significantText(text);
            this.significantOnOldServers = text == null ? null : significantText(lineReadByOldServers(channel, text));
            this.rawLength = text == null ? 0 : text.length();
            this.receivedAtNanos = receivedAtNanos;
        }

        private boolean expiredAt(long now) {
            return now - receivedAtNanos > DENIAL_LIFETIME_NANOS;
        }

        private boolean covers(String eventText) {
            String denied = significant;
            if (denied == null) return true;
            String event = significantText(eventText);
            if (event.equals(denied) || event.equals(significantOnOldServers)) return true;
            boolean mayBeTruncated = rawLength >= SHORTEST_SERVER_TRUNCATION && eventText.length() >= SHORTEST_SERVER_TRUNCATION - 1;
            return mayBeTruncated && (denied.startsWith(event) || event.startsWith(denied));
        }
    }
}
