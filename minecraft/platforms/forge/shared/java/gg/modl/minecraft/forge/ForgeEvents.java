package gg.modl.minecraft.forge;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.function.Consumer;

public final class ForgeEvents {
    private ForgeEvents() {
    }

    public static <T extends Event> void on(Class<T> type, Consumer<T> listener) {
        on(EventPriority.NORMAL, type, listener);
    }

    public static <T extends Event> void on(EventPriority priority, Class<T> type, Consumer<T> listener) {
        MinecraftForge.EVENT_BUS.addListener(priority, false, type, listener);
    }
}
