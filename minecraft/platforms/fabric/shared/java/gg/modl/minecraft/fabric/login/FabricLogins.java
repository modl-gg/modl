package gg.modl.minecraft.fabric.login;

import com.mojang.authlib.GameProfile;
import gg.modl.minecraft.core.boot.LoginEntrance;
import gg.modl.minecraft.core.login.LoginAttempt;
import gg.modl.minecraft.fabric.compat.Profiles;
import gg.modl.minecraft.fabric.text.FabricText;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.UUID;

public final class FabricLogins {
    private static volatile LoginGate<ServerLoginPacketListenerImpl> gate =
            LoginGate.refusing(LoginEntrance.LOCALE_UNAVAILABLE_REFUSAL);

    private FabricLogins() {
    }

    public static void install(LoginGate<ServerLoginPacketListenerImpl> installed) {
        gate = installed;
    }

    public static boolean holds(ServerLoginPacketListenerImpl listener, MinecraftServer server, Connection connection,
                                GameProfile profile) {
        LoginGate<ServerLoginPacketListenerImpl> current = gate;
        UUID id = Profiles.id(profile);
        SocketAddress address = connection.getRemoteAddress();
        if (Profiles.vanillaRefusal(server, address, profile) != null) {
            current.skip(listener, id);
            return false;
        }
        LoginStep step = current.step(listener, () -> new LoginAttempt(id, Profiles.name(profile), hostOf(address),
                Profiles.textures(profile)));
        if (step.proceeds()) return false;
        String refusal = step.refusal();
        if (refusal != null) listener.disconnect(FabricText.colored(refusal));
        return true;
    }

    private static String hostOf(SocketAddress address) {
        if (address instanceof InetSocketAddress socket) {
            return socket.getAddress() != null ? socket.getAddress().getHostAddress() : socket.getHostString();
        }
        return address.toString();
    }
}
