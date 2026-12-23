package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.support.RecordingPluginLogger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class VoiceIntegrationRegistryTest {
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final VoiceHost host = mock(VoiceHost.class);

    @Test
    void anAttachedPluginIsAnnouncedOnceWithWhatItEnforces() {
        FakeIntegration svc = new FakeIntegration(VoicePluginType.SIMPLE_VOICE_CHAT, "2.6.27",
                EnumSet.of(VoiceCapability.MUTE, VoiceCapability.AUDIENCE));
        VoiceIntegrationRegistry registry = new VoiceIntegrationRegistry(Collections.<VoiceIntegration>singletonList(svc), logger);

        assertTrue(registry.enable(host));
        assertFalse(registry.refresh());

        assertEquals(Collections.singletonList("Voice chat integration: Simple Voice Chat 2.6.27 (mutes)"), logger.infos());
        VoiceStatus status = registry.status();
        assertTrue(status.isMutesActive());
        assertFalse(status.isNativeMuteIndicator());
        assertEquals("2.6.27", status.getDetected().get(0).getVersion());
    }

    @Test
    void aPluginModlCannotDriveIsNamedWithTheReasonAndNotRetriedForTheSameVersion() {
        FakeIntegration plasmo = new FakeIntegration(VoicePluginType.PLASMO_VOICE, "2.1.17", EnumSet.noneOf(VoiceCapability.class));
        plasmo.refusal = new VoiceIntegrationUnsupported("its addon did not load");
        VoiceIntegrationRegistry registry = new VoiceIntegrationRegistry(Collections.<VoiceIntegration>singletonList(plasmo), logger);

        registry.enable(host);
        registry.refresh();

        assertEquals(Collections.singletonList(
                "Voice chat integration failed: Plasmo Voice 2.1.17 is not supported (its addon did not load)."), logger.warnings());
        assertFalse(registry.status().isMutesActive());
        assertEquals(1, registry.status().getDetected().size());
    }

    @Test
    void aPluginThatIsNotReadyYetIsRetriedWithoutAFailureLine() {
        FakeIntegration svc = new FakeIntegration(VoicePluginType.SIMPLE_VOICE_CHAT, "2.6.27", EnumSet.of(VoiceCapability.MUTE));
        svc.refusal = new VoiceIntegrationNotReady("it has not loaded modl's voice chat plugin yet");
        VoiceIntegrationRegistry registry = new VoiceIntegrationRegistry(Collections.<VoiceIntegration>singletonList(svc), logger);

        assertTrue(registry.enable(host));
        assertEquals(1, registry.status().getDetected().size());
        assertFalse(registry.retryPending());
        assertTrue(logger.warnings().isEmpty());
        assertFalse(registry.status().isMutesActive());

        svc.refusal = null;
        assertTrue(registry.retryPending());
        assertTrue(registry.status().isMutesActive());
        assertEquals(Collections.singletonList("Voice chat integration: Simple Voice Chat 2.6.27 (mutes)"), logger.infos());
        assertFalse(registry.retryPending());
        assertEquals(1, svc.attached);
    }

    @Test
    void aNewVersionIsAttachedAfreshAndARemovedPluginIsDetached() {
        FakeIntegration svc = new FakeIntegration(VoicePluginType.SIMPLE_VOICE_CHAT, "2.6.27",
                EnumSet.of(VoiceCapability.MUTE, VoiceCapability.NATIVE_MUTE_INDICATOR));
        VoiceIntegrationRegistry registry = new VoiceIntegrationRegistry(Arrays.<VoiceIntegration>asList(svc), logger);
        registry.enable(host);

        svc.version = "2.7.0";
        assertTrue(registry.refresh());
        assertEquals(1, svc.detached);
        assertEquals(2, svc.attached);

        svc.version = null;
        assertTrue(registry.refresh());
        assertEquals(2, svc.detached);
        assertTrue(registry.status().getDetected().isEmpty());
    }

    @Test
    void capabilitiesAreReadLiveSoAnAddonThatStartsLaterCounts() {
        FakeIntegration plasmo = new FakeIntegration(VoicePluginType.PLASMO_VOICE, "2.1.17", EnumSet.noneOf(VoiceCapability.class));
        VoiceIntegrationRegistry registry = new VoiceIntegrationRegistry(Collections.<VoiceIntegration>singletonList(plasmo), logger);
        registry.enable(host);
        assertFalse(registry.status().isMutesActive());

        assertTrue(logger.infos().isEmpty());
        assertFalse(registry.announceReady());

        plasmo.capabilities.add(VoiceCapability.MUTE);
        plasmo.capabilities.add(VoiceCapability.NATIVE_MUTE_INDICATOR);

        assertTrue(registry.status().isMutesActive());
        assertTrue(registry.status().isNativeMuteIndicator());
        assertTrue(registry.announceReady());
        assertFalse(registry.announceReady());
        assertEquals(Collections.singletonList("Voice chat integration: Plasmo Voice 2.1.17 (mutes)"), logger.infos());
    }

    @Test
    void theInstalledVersionIsReadOnlyWhenTheRegistryRefreshes() {
        FakeIntegration svc = new FakeIntegration(VoicePluginType.SIMPLE_VOICE_CHAT, "2.6.27", EnumSet.of(VoiceCapability.MUTE));
        svc.refusal = new VoiceIntegrationNotReady("it has not loaded modl's voice chat plugin yet");
        VoiceIntegrationRegistry registry = new VoiceIntegrationRegistry(Collections.<VoiceIntegration>singletonList(svc), logger);
        registry.enable(host);
        int reads = svc.versionReads;

        registry.status();
        registry.retryPending();
        registry.announceReady();
        assertEquals(reads, svc.versionReads);

        svc.version = null;
        assertEquals(1, registry.status().getDetected().size());
        assertTrue(registry.refresh());
        assertTrue(registry.status().getDetected().isEmpty());
        assertFalse(registry.needsWatching());
    }

    @Test
    void nothingNeedsWatchingWithoutAPluginAndAnAttachedOneDoes() {
        FakeIntegration svc = new FakeIntegration(VoicePluginType.SIMPLE_VOICE_CHAT, "2.6.27", EnumSet.of(VoiceCapability.MUTE));
        svc.version = null;
        VoiceIntegrationRegistry registry = new VoiceIntegrationRegistry(Collections.<VoiceIntegration>singletonList(svc), logger);
        registry.enable(host);
        assertFalse(registry.needsWatching());

        svc.version = "2.6.27";
        assertTrue(registry.refresh());
        assertTrue(registry.needsWatching());
    }

    @Test
    void theConsoleLineLeavesOutCapabilitiesWithoutAName() {
        DetectedVoicePlugin plugin = new DetectedVoicePlugin(VoicePluginType.SIMPLE_VOICE_CHAT, "2.6.27");

        assertEquals("Voice chat integration: Simple Voice Chat 2.6.27",
                VoiceIntegrationRegistry.attachedLine(plugin, EnumSet.of(VoiceCapability.AUDIENCE)));
        assertEquals("Voice chat integration: Simple Voice Chat 2.6.27 (mutes, evidence)",
                VoiceIntegrationRegistry.attachedLine(plugin, EnumSet.of(VoiceCapability.MUTE, VoiceCapability.CAPTURE)));
    }

    private static final class FakeIntegration implements VoiceIntegration {
        private final VoicePluginType type;
        private final Set<VoiceCapability> capabilities;
        private @Nullable String version;
        private @Nullable RuntimeException refusal;
        private int attached;
        private int detached;
        private int versionReads;

        private FakeIntegration(VoicePluginType type, String version, Set<VoiceCapability> capabilities) {
            this.type = type;
            this.version = version;
            this.capabilities = capabilities;
        }

        @Override
        public VoicePluginType type() {
            return type;
        }

        @Override
        public @Nullable String installedVersion() {
            versionReads++;
            return version;
        }

        @Override
        public VoiceAttachment attach(VoiceHost host) {
            RuntimeException refused = refusal;
            if (refused != null) throw refused;
            attached++;
            return new VoiceAttachment() {
                @Override
                public Set<VoiceCapability> capabilities() {
                    return capabilities;
                }

                @Override
                public void detach() {
                    detached++;
                }
            };
        }
    }
}
