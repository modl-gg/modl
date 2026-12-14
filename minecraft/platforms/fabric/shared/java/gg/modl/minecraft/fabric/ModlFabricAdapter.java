package gg.modl.minecraft.fabric;

public final class ModlFabricAdapter implements FabricAdapter {
    @Override
    public void initialize() {
        FabricStart start = new FabricStart();
        start.shutDownWithServer();
        if (start.loadLibraries()) {
            new FabricModl(start).initialize();
        } else {
            start.failClosed();
        }
    }
}
