package gg.modl.minecraft.fabric;

import gg.modl.minecraft.core.connection.ConnectionConfig;

public final class ModlFabricAdapter implements FabricAdapter {
    @Override
    public void initialize() {
        FabricStart start = new FabricStart();
        start.shutDownWithServer();
        start.checkLoginsThroughLifecycle();
        ConnectionConfig config = start.load();
        if (config != null && config.getMode().isMember()) {
            start.admitLoginsAsMember();
            FabricModl.member(start, config);
            return;
        }
        start.lifecycle().enable(start.startupRequest(), FabricModl.core(start));
    }
}
