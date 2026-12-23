package gg.modl.minecraft.voice.svc;

import gg.modl.minecraft.core.voice.VoiceAttachment;
import gg.modl.minecraft.core.voice.VoiceBridges;
import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.minecraft.core.voice.VoiceIntegration;
import gg.modl.minecraft.core.voice.VoiceIntegrationNotReady;
import gg.modl.minecraft.core.voice.VoicePluginType;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class SvcVoiceIntegration implements VoiceIntegration {
    private final Supplier<@Nullable String> installedVersion;
    private final Supplier<Map<String, Object>> holder;
    private final LongSupplier clock;

    public SvcVoiceIntegration(Supplier<@Nullable String> installedVersion) {
        this(installedVersion, () -> VoiceBridges.holder(SvcBridge.BRIDGE_NAME), System::currentTimeMillis);
    }

    SvcVoiceIntegration(Supplier<@Nullable String> installedVersion, Supplier<Map<String, Object>> holder,
                        LongSupplier clock) {
        this.installedVersion = installedVersion;
        this.holder = holder;
        this.clock = clock;
    }

    @Override
    public VoicePluginType type() {
        return VoicePluginType.SIMPLE_VOICE_CHAT;
    }

    @Override
    public @Nullable String installedVersion() {
        return installedVersion.get();
    }

    @Override
    public VoiceAttachment attach(VoiceHost host) {
        Map<String, Object> bridgeHolder = holder.get();
        if (bridgeHolder.get(SvcBridge.BRIDGE) == null) {
            throw new VoiceIntegrationNotReady("it has not loaded modl's voice chat plugin yet");
        }
        SvcAttachment attachment = new SvcAttachment(bridgeHolder, host, ForcedMute.probe(), clock);
        attachment.start();
        return attachment;
    }
}
