package gg.modl.minecraft.voice.svc;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import gg.modl.minecraft.core.voice.VoiceBridges;

import java.util.Map;

public final class SvcBridgeRegistry {
    private SvcBridgeRegistry() {
    }

    public static boolean registerWith(BukkitVoicechatService service) {
        return registerWith(VoiceBridges.holder(SvcBridge.BRIDGE_NAME), service);
    }

    static boolean registerWith(Map<String, Object> holder, BukkitVoicechatService service) {
        synchronized (holder) {
            if (holder.get(SvcBridge.SERVICE) == service && holder.get(SvcBridge.BRIDGE) != null) return false;
            holder.remove(SvcBridge.API);
            SvcBridge bridge = new SvcBridge(holder);
            service.registerPlugin(bridge);
            holder.put(SvcBridge.SERVICE, service);
            return true;
        }
    }
}
