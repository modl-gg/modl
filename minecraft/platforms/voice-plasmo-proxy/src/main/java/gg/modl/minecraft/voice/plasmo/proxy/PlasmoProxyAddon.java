package gg.modl.minecraft.voice.plasmo.proxy;

import gg.modl.minecraft.core.voice.VoiceHost;
import gg.modl.minecraft.voice.plasmo.PlasmoMuteListener;
import org.jspecify.annotations.Nullable;
import su.plo.voice.api.addon.AddonInitializer;
import su.plo.voice.api.addon.AddonLoaderScope;
import su.plo.voice.api.addon.InjectPlasmoVoice;
import su.plo.voice.api.addon.annotation.Addon;
import su.plo.voice.api.proxy.PlasmoVoiceProxy;

import java.util.function.LongSupplier;

@Addon(id = PlasmoProxyAddon.ID, name = "modl", scope = AddonLoaderScope.PROXY, version = "3", authors = {"modl"})
public final class PlasmoProxyAddon implements AddonInitializer {
    public static final String ID = "pv-addon-modl-proxy";

    @InjectPlasmoVoice
    private @Nullable PlasmoVoiceProxy voiceProxy;

    private final VoiceHost host;
    private final LongSupplier clock;
    private volatile boolean initialized;

    PlasmoProxyAddon(VoiceHost host, LongSupplier clock) {
        this.host = host;
        this.clock = clock;
    }

    @Override
    public void onAddonInitialize() {
        PlasmoVoiceProxy proxy = voiceProxy;
        if (proxy == null) return;
        proxy.getEventBus().register(this, new PlasmoMuteListener(host, clock, PlasmoMuteListener.AudienceSink.NONE));
        initialized = true;
    }

    @Override
    public void onAddonShutdown() {
        initialized = false;
        PlasmoVoiceProxy proxy = voiceProxy;
        if (proxy != null) proxy.getEventBus().unregister(this);
    }

    boolean initialized() {
        return initialized;
    }
}
