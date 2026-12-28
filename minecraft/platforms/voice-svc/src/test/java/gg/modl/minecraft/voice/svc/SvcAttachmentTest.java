package gg.modl.minecraft.voice.svc;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import gg.modl.minecraft.core.voice.VoiceCapability;
import gg.modl.minecraft.core.voice.VoiceEvidenceTap;
import gg.modl.minecraft.core.voice.VoiceIntegrationNotReady;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SvcAttachmentTest {
    private static final long NOW = 1_000_000L;

    private final Map<String, Object> holder = new ConcurrentHashMap<>();
    private final RecordingVoiceHost host = new RecordingVoiceHost();
    private final UUID speaker = UUID.randomUUID();

    @Test
    void attachingBeforeTheBridgeExistsIsNotReady() {
        SvcVoiceIntegration integration = new SvcVoiceIntegration(() -> "2.6.27", () -> holder, () -> NOW);
        assertThrows(VoiceIntegrationNotReady.class, () -> integration.attach(host));
    }

    @Test
    void aMutedSpeakerIsCancelledAndNotified() {
        SvcAttachment attachment = attached(ForcedMute.probe());
        host.roster.mute(speaker, VoiceMuteRoster.PERMANENT);
        AtomicBoolean cancelled = new AtomicBoolean();

        attachment.accept(microphone(speaker, cancelled));

        assertTrue(cancelled.get());
        assertEquals(1, host.notified.size());
    }

    @Test
    void anExpiredMuteNoLongerCancels() {
        SvcAttachment attachment = attached(ForcedMute.probe());
        host.roster.mute(speaker, NOW - 1);
        AtomicBoolean cancelled = new AtomicBoolean();

        attachment.accept(microphone(speaker, cancelled));

        assertFalse(cancelled.get());
        assertTrue(host.notified.isEmpty());
    }

    @Test
    void anUnmutedSpeakerReachesTheEvidenceTap() {
        List<UUID> packets = new ArrayList<>();
        host.evidence = new VoiceEvidenceTap() {
            @Override
            public boolean wantsPackets(UUID player) {
                return true;
            }

            @Override
            public boolean wantsAudience(UUID player) {
                return false;
            }

            @Override
            public void onPacket(UUID player, byte[] data, int flags) {
                packets.add(player);
            }

            @Override
            public void onAudience(UUID player, Collection<UUID> listeners, long groupHash) {
            }
        };
        SvcAttachment attachment = attached(ForcedMute.probe());

        attachment.accept(microphone(speaker, new AtomicBoolean()));

        assertEquals(1, packets.size());
    }

    @Test
    void withoutTheNativeSetterOnlyMutesAreReported() {
        SvcAttachment attachment = attached(ForcedMute.probe());
        assertFalse(attachment.capabilities().contains(VoiceCapability.NATIVE_MUTE_INDICATOR));
        assertTrue(attachment.capabilities().contains(VoiceCapability.MUTE));
    }

    @Test
    void theNativeSetterFollowsTheRosterAndIsLiftedOnDetach() {
        List<String> calls = new ArrayList<>();
        holder.put(SvcBridge.API, forceMuteApi(calls));
        SvcAttachment attachment = attached(new ForcedMute(ForceMuteApi.class));
        assertTrue(attachment.capabilities().contains(VoiceCapability.NATIVE_MUTE_INDICATOR));

        host.roster.mute(speaker, VoiceMuteRoster.PERMANENT);
        host.roster.unmute(speaker);
        host.roster.mute(speaker, VoiceMuteRoster.PERMANENT);
        attachment.detach();

        assertEquals(Arrays.asList(speaker + "=true", speaker + "=false", speaker + "=true", speaker + "=false"), calls);
        assertNull(holder.get(SvcBridge.TARGET));
    }

    @Test
    void theNativeMuteIsLiftedWhenTheMuteEndsWithoutAnAnswerFromThePanel() {
        List<String> calls = new ArrayList<>();
        holder.put(SvcBridge.API, forceMuteApi(calls));
        attached(new ForcedMute(ForceMuteApi.class));
        host.roster.mute(speaker, NOW + 1);

        host.roster.expire(NOW + 1);

        assertEquals(Arrays.asList(speaker + "=true", speaker + "=false"), calls);
    }

    @Test
    void aMuteThatEndsWhileItIsBeingAppliedIsLifted() throws Exception {
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch applying = new CountDownLatch(1);
        CountDownLatch ended = new CountDownLatch(1);
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put(ForcedMute.METHOD_NAME, args -> {
            if ((Boolean) args[2]) {
                applying.countDown();
                awaitQuietly(ended);
            }
            calls.add(args[1] + "=" + args[2]);
            return null;
        });
        holder.put(SvcBridge.API, Fakes.proxy(answers, ForceMuteApi.class));
        attached(new ForcedMute(ForceMuteApi.class));

        Thread muting = new Thread(() -> host.roster.mute(speaker, NOW + 1));
        muting.start();
        assertTrue(applying.await(10, TimeUnit.SECONDS));
        Thread expiring = new Thread(() -> host.roster.expire(NOW + 1));
        expiring.start();
        expiring.join(200);
        ended.countDown();
        muting.join(10_000);
        expiring.join(10_000);

        assertEquals(Arrays.asList(speaker + "=true", speaker + "=false"), calls);
    }

    @Test
    void aDetachedAttachmentMutesNobodyAgain() {
        List<String> calls = new ArrayList<>();
        holder.put(SvcBridge.API, forceMuteApi(calls));
        SvcAttachment attachment = attached(new ForcedMute(ForceMuteApi.class));
        attachment.detach();

        host.roster.mute(speaker, VoiceMuteRoster.PERMANENT);
        attachment.accept(event(SvcBridge.CONNECTED, speaker));

        assertTrue(calls.isEmpty());
    }

    @Test
    void aPlayerUnmutedWhileOutOfVoiceIsReleasedAndReleasedAgainWhenTheyReconnect() {
        List<String> calls = new ArrayList<>();
        holder.put(SvcBridge.API, forceMuteApi(calls));
        host.online.add(speaker);
        SvcAttachment attachment = attached(new ForcedMute(ForceMuteApi.class));

        host.roster.mute(speaker, VoiceMuteRoster.PERMANENT);
        attachment.accept(event(SvcBridge.DISCONNECTED, speaker));
        host.roster.unmute(speaker);
        attachment.accept(event(SvcBridge.CONNECTED, speaker));

        assertEquals(Arrays.asList(speaker + "=true", speaker + "=false", speaker + "=false"), calls);
    }

    @Test
    void aForcedPlayerWhoLeftTheServerIsForgotten() {
        List<String> calls = new ArrayList<>();
        holder.put(SvcBridge.API, forceMuteApi(calls));
        host.online.add(speaker);
        SvcAttachment attachment = attached(new ForcedMute(ForceMuteApi.class));

        host.roster.mute(speaker, VoiceMuteRoster.PERMANENT);
        host.online.remove(speaker);
        attachment.accept(event(SvcBridge.DISCONNECTED, speaker));
        host.roster.unmute(speaker);
        attachment.detach();

        assertEquals(Arrays.asList(speaker + "=true"), calls);
    }

    @Test
    void attachingForcesTheMutesOfPlayersAlreadyOnline() {
        List<String> calls = new ArrayList<>();
        holder.put(SvcBridge.API, forceMuteApi(calls));
        host.online.add(speaker);
        host.roster.mute(speaker, VoiceMuteRoster.PERMANENT);

        attached(new ForcedMute(ForceMuteApi.class));

        assertEquals(Arrays.asList(speaker + "=true"), calls);
    }

    @Test
    void playersAlreadyInVoiceWhenItAttachesStartTheirSessions() {
        UUID disabled = UUID.randomUUID();
        UUID outside = UUID.randomUUID();
        Map<UUID, Object> connections = new HashMap<>();
        connections.put(speaker, connection(true, false));
        connections.put(disabled, connection(true, true));
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put("getConnectionOf", args -> connections.get(args[0]));
        holder.put(SvcBridge.API, Fakes.proxy(answers, VoicechatServerApi.class));
        host.online.add(speaker);
        host.online.add(disabled);
        host.online.add(outside);

        attached(ForcedMute.probe());

        assertEquals(Arrays.asList(speaker), host.connected);
    }

    @Test
    void theBridgeForwardsOnlyThePacketsTheAttachmentWants() {
        attached(ForcedMute.probe());
        @SuppressWarnings("unchecked")
        Predicate<UUID> gate = (Predicate<UUID>) holder.get(SvcBridge.GATE);
        assertFalse(gate.test(speaker));

        host.roster.mute(speaker, VoiceMuteRoster.PERMANENT);
        assertTrue(gate.test(speaker));

        host.roster.unmute(speaker);
        host.evidence = new VoiceEvidenceTap() {
            @Override
            public boolean wantsPackets(UUID player) {
                return true;
            }

            @Override
            public boolean wantsAudience(UUID player) {
                return false;
            }

            @Override
            public void onPacket(UUID player, byte[] data, int flags) {
            }

            @Override
            public void onAudience(UUID player, Collection<UUID> listeners, long groupHash) {
            }
        };
        assertTrue(gate.test(speaker));
    }

    @Test
    void sessionsAreForwarded() {
        SvcAttachment attachment = attached(ForcedMute.probe());
        attachment.accept(event(SvcBridge.CONNECTED, speaker));
        attachment.accept(event(SvcBridge.DISCONNECTED, speaker));
        assertEquals(Arrays.asList(speaker), host.connected);
        assertEquals(Arrays.asList(speaker), host.disconnected);
    }

    @Test
    void theAttachmentBecomesTheBridgeTarget() {
        SvcAttachment attachment = attached(ForcedMute.probe());
        assertSame(attachment, holder.get(SvcBridge.TARGET));
        assertTrue(holder.get(SvcBridge.TARGET) instanceof Consumer);
    }

    private SvcAttachment attached(ForcedMute forcedMute) {
        holder.put(SvcBridge.BRIDGE, Fakes.proxy(Fakes.answers(), VoicechatPlugin.class));
        SvcAttachment attachment = new SvcAttachment(holder, host, forcedMute, () -> NOW);
        attachment.start();
        return attachment;
    }

    private static Object connection(boolean connected, boolean disabled) {
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put("isConnected", args -> connected);
        answers.put("isDisabled", args -> disabled);
        return Fakes.proxy(answers, VoicechatConnection.class);
    }

    private static Map<String, Object> microphone(UUID player, AtomicBoolean cancelled) {
        Map<String, Object> event = event(SvcBridge.MICROPHONE, player);
        event.put(SvcBridge.WHISPERING, false);
        event.put(SvcBridge.OPUS, new byte[] {1});
        event.put(SvcBridge.CANCEL, (Runnable) () -> cancelled.set(true));
        return event;
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static Map<String, Object> event(String kind, UUID player) {
        Map<String, Object> event = new HashMap<>();
        event.put(SvcBridge.EVENT, kind);
        event.put(SvcBridge.PLAYER, player);
        return event;
    }

    private static Object forceMuteApi(List<String> calls) {
        Map<String, Function<Object[], Object>> answers = Fakes.answers();
        answers.put(ForcedMute.METHOD_NAME, args -> {
            calls.add(args[1] + "=" + args[2]);
            return null;
        });
        return Fakes.proxy(answers, ForceMuteApi.class);
    }

    public interface ForceMuteApi extends VoicechatServerApi {
        void setForceMuted(VoicechatPlugin plugin, UUID player, boolean muted);
    }
}
