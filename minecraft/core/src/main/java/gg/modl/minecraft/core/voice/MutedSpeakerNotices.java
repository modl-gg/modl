package gg.modl.minecraft.core.voice;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.LongSupplier;

public final class MutedSpeakerNotices implements MutedSpeakerNotifier {
    static final long THROTTLE_MILLIS = 30_000L;

    private final VoiceMuteRoster roster;
    private final VoicePlayers players;
    private final VoiceTexts texts;
    private final LongSupplier clock;
    private final ConcurrentMap<UUID, Long> lastNotice = new ConcurrentHashMap<>();

    public MutedSpeakerNotices(VoiceMuteRoster roster, VoicePlayers players, VoiceTexts texts, LongSupplier clock) {
        this.roster = roster;
        this.players = players;
        this.texts = texts;
        this.clock = clock;
    }

    @Override
    public void speakingWhileMuted(UUID player) {
        long now = clock.getAsLong();
        Long previous = lastNotice.get(player);
        if (previous != null && now - previous < THROTTLE_MILLIS) return;
        if (previous == null ? lastNotice.putIfAbsent(player, now) != null : !lastNotice.replace(player, previous, now)) return;
        long until = roster.mutedUntil(player);
        long remaining = until == VoiceMuteRoster.PERMANENT ? Long.MAX_VALUE : until - now;
        players.runForPlayer(player, () -> players.sendActionBar(player, texts.mutedNotice(remaining)));
    }

    public void forget(UUID player) {
        lastNotice.remove(player);
    }
}
