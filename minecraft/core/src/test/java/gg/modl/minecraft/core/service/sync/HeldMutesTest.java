package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class HeldMutesTest {
    private static final long HOUR = 3_600_000L;

    private final UUID uuid = UUID.randomUUID();
    private final CachedProfileRegistry registry = new CachedProfileRegistry();
    private final CachedProfile profile = registry.createProfile(uuid, PlayerConnection.of(new Object()));
    private final List<AbstractPlayer> online = Collections.singletonList(new AbstractPlayer(uuid, "Muted", true));

    @Test
    void aMuteMissingFromTheSetIsLifted() {
        profile.setActiveMute(mute("MUTE0001", null));
        HeldMutes held = HeldMutes.of(online, new Cache(registry));

        held.reconcile(Collections.<SyncResponse.PendingPunishment>emptyList());

        assertNull(profile.getActiveMute());
        assertFalse(profile.isMuted());
    }

    @Test
    void aShortenedMuteTakesItsNewExpiry() {
        profile.setActiveMute(mute("MUTE0001", null));
        HeldMutes held = HeldMutes.of(online, new Cache(registry));
        long expiry = System.currentTimeMillis() + HOUR;

        held.reconcile(Collections.singletonList(pending(mute("MUTE0001", expiry))));

        assertEquals(expiry, profile.getActiveMute().getExpiration());
    }

    @Test
    void anotherMuteInForceReplacesTheHeldOneAndKeepsThePlayerMuted() {
        profile.setActiveMute(mute("NEWMUTE1", null));
        HeldMutes held = HeldMutes.of(online, new Cache(registry));
        SimplePunishment older = mute("OLDMUTE1", null);

        held.reconcile(Arrays.asList(pending(ban("BAN00001")), pending(older)));

        assertSame(older, profile.getActiveMute());
    }

    @Test
    void aMuteThatArrivedDuringTheSyncIsKept() {
        profile.setActiveMute(mute("MUTE0001", null));
        HeldMutes held = HeldMutes.of(online, new Cache(registry));
        SimplePunishment arrived = mute("MUTE0002", null);
        profile.setActiveMute(arrived);

        held.reconcile(Collections.<SyncResponse.PendingPunishment>emptyList());

        assertSame(arrived, profile.getActiveMute());
    }

    @Test
    void aPlayerWhoHeldNoMuteIsLeftToTheDelivery() {
        HeldMutes held = HeldMutes.of(online, new Cache(registry));

        held.reconcile(Collections.singletonList(pending(mute("MUTE0001", null))));

        assertNull(profile.getActiveMute());
    }

    private SyncResponse.PendingPunishment pending(SimplePunishment punishment) {
        return new SyncResponse.PendingPunishment(uuid.toString(), "Muted", punishment);
    }

    private static SimplePunishment mute(String id, @Nullable Long expiration) {
        return new SimplePunishment("MUTE", "MUTE", expiration, "Spam", id, null, null, null, true, 1, false);
    }

    private static SimplePunishment ban(String id) {
        return new SimplePunishment("BAN", "BAN", null, "Cheating", id, null, null, null, true, 2, false);
    }
}
