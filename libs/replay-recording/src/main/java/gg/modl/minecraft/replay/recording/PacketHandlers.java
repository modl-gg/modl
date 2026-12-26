package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class PacketHandlers {
    private final Map<PacketTypeCommon, SendHandler> sends = new HashMap<>();
    private final Map<PacketTypeCommon, ReceiveHandler> receives = new HashMap<>();

    void onSend(PacketTypeCommon type, SendHandler handler) {
        sends.put(type, handler);
    }

    void onReceive(PacketTypeCommon type, ReceiveHandler handler) {
        receives.put(type, handler);
    }

    Set<PacketTypeCommon> registeredTypes() {
        Set<PacketTypeCommon> types = new HashSet<>(sends.keySet());
        types.addAll(receives.keySet());
        return types;
    }

    @Nullable SendHandler send(PacketTypeCommon type) {
        return sends.get(type);
    }

    @Nullable ReceiveHandler receive(PacketTypeCommon type) {
        return receives.get(type);
    }
}
