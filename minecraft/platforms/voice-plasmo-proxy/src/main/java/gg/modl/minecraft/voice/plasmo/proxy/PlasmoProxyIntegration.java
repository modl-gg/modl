package gg.modl.minecraft.voice.plasmo.proxy;

import gg.modl.minecraft.core.voice.VoiceAttachment;
import gg.modl.minecraft.core.voice.VoiceCapability;
import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.minecraft.core.voice.VoiceIntegration;
import gg.modl.minecraft.core.voice.VoicePluginType;
import org.jspecify.annotations.Nullable;
import su.plo.voice.api.proxy.PlasmoVoiceProxy;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;

public final class PlasmoProxyIntegration implements VoiceIntegration {
    private final Supplier<@Nullable String> installedVersion;

    public PlasmoProxyIntegration(Supplier<@Nullable String> installedVersion) {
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
        PlasmoProxyAddon addon = new PlasmoProxyAddon(host, System::currentTimeMillis);
        PlasmoVoiceProxy.getAddonsLoader().load(addon);
        return new VoiceAttachment() {
            @Override
            public Set<VoiceCapability> capabilities() {
                return addon.initialized() ? EnumSet.of(VoiceCapability.MUTE) : EnumSet.noneOf(VoiceCapability.class);
            }

            @Override
            public void detach() {
                PlasmoVoiceProxy.getAddonsLoader().unload(addon);
            }
        };
    }
}
