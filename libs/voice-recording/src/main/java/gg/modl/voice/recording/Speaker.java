package gg.modl.voice.recording;

import gg.modl.evidence.budget.EvidenceShare;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

final class Speaker {
    static final long NOT_DEPARTED = -1L;

    private final UUID uuid;
    private final AudienceLog audience;
    private final MutedAttempts muted = new MutedAttempts();
    private volatile String name;
    private volatile BufferRank rank = BufferRank.EVERYONE;
    private volatile long departedAtMs = NOT_DEPARTED;
    private volatile long lastPacketMs;
    private volatile long backOffUntilMs = Long.MIN_VALUE;
    private volatile @Nullable SpeakerRing ring;

    Speaker(UUID uuid, String name, EvidenceShare share) {
        this.uuid = uuid;
        this.name = name;
        this.audience = new AudienceLog(share);
    }

    UUID uuid() {
        return uuid;
    }

    String name() {
        return name;
    }

    void name(String name) {
        this.name = name;
    }

    BufferRank rank() {
        return rank;
    }

    void rank(BufferRank rank) {
        this.rank = rank;
    }

    boolean departed() {
        return departedAtMs != NOT_DEPARTED;
    }

    long departedAtMs() {
        return departedAtMs;
    }

    void depart(long nowMs) {
        departedAtMs = nowMs;
    }

    void rejoin() {
        departedAtMs = NOT_DEPARTED;
    }

    long lastPacketMs() {
        return lastPacketMs;
    }

    void spoke(long nowMs) {
        lastPacketMs = nowMs;
    }

    boolean backingOff(long nowMs) {
        return nowMs < backOffUntilMs;
    }

    void backOff(long untilMs) {
        backOffUntilMs = untilMs;
    }

    AudienceLog audience() {
        return audience;
    }

    MutedAttempts muted() {
        return muted;
    }

    @Nullable SpeakerRing ring() {
        return ring;
    }

    void ring(@Nullable SpeakerRing ring) {
        this.ring = ring;
    }

    int shedOrder(Speaker other) {
        if (departed() != other.departed()) return departed() ? -1 : 1;
        if (departed()) return Long.compare(departedAtMs, other.departedAtMs);
        int byRank = rank.compareTo(other.rank);
        if (byRank != 0) return byRank;
        return Long.compare(lastPacketMs, other.lastPacketMs);
    }

    boolean ranksBelow(Speaker other) {
        if (departed() != other.departed()) return departed();
        return !departed() && rank.compareTo(other.rank) < 0;
    }
}
