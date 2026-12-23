package gg.modl.minecraft.voice.plasmo;

import gg.modl.minecraft.core.voice.VoiceAttachment;
import gg.modl.minecraft.core.voice.VoiceCapability;
import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.minecraft.core.voice.VoiceIntegration;
import gg.modl.minecraft.core.voice.VoicePluginType;
import org.jspecify.annotations.Nullable;
import su.plo.voice.api.server.PlasmoVoiceServer;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;

public final class PlasmoServerIntegration implements VoiceIntegration {
    private final Supplier<@Nullable String> installedVersion;

    public PlasmoServerIntegration(Supplier<@Nullable String> installedVersion) {
        this.installedVersion = installedVersion;
    }

    @Override
    public VoicePluginType type() {
        return VoicePluginType.PLASMO_VOICE;
    }

    @Override
    public @Nullable String installedVersion() {
        return installedVersion.get();
    }

    @Override
    public VoiceAttachment attach(VoiceHost host) {
        PlasmoServerAddon addon = new PlasmoServerAddon(host, System::currentTimeMillis);
        PlasmoVoiceServer.getAddonsLoader().load(addon);
        return new VoiceAttachment() {
            @Override
            public Set<VoiceCapability> capabilities() {
                if (!addon.initialized()) return EnumSet.noneOf(VoiceCapability.class);
                Set<VoiceCapability> capabilities = EnumSet.of(VoiceCapability.MUTE, VoiceCapability.NATIVE_MUTE_INDICATOR,
                        VoiceCapability.AUDIENCE);
                if (addon.decrypting()) capabilities.add(VoiceCapability.CAPTURE);
                return capabilities;
            }

            @Override
            public void detach() {
                PlasmoVoiceServer.getAddonsLoader().unload(addon);
            }
        };
    }
}
