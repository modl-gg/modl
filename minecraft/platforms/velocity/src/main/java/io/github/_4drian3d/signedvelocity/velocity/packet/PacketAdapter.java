package io.github._4drian3d.signedvelocity.velocity.packet;

public interface PacketAdapter {
    void register();

    static void registerAdapter() {
        if (packetEventsInstalled()) {
            new PacketEventsAdapter().register();
        }
    }

    private static boolean packetEventsInstalled() {
        try {
            Class.forName("com.github.retrooper.packetevents.PacketEvents");
            return true;
        } catch (ClassNotFoundException missing) {
            return false;
        }
    }
}
