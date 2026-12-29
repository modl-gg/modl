package gg.modl.minecraft.modded.adapter.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.injection.Inject;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

record ChatTask(String name, String descriptor, List<String> calls) {
    static final String LISTENER = TargetBytecode.internalName(ServerGamePacketListenerImpl.class);

    static ChatTask filtering() throws IOException {
        String filter = filterCall();
        List<Map.Entry<String, List<String>>> filtering = TargetBytecode.callsByMethod(LISTENER).entrySet().stream()
                .filter(method -> method.getValue().contains(filter))
                .toList();
        if (filtering.size() != 1) throw new AssertionError("exactly one chat task filters the message: " + filtering);
        String key = filtering.get(0).getKey();
        int descriptorStart = key.indexOf('(');
        return new ChatTask(key.substring(0, descriptorStart), key.substring(descriptorStart), filtering.get(0).getValue());
    }

    static String filterCall() {
        return decision().at()[0].target().substring(1);
    }

    static List<String> selectedNames() {
        return List.of(decision().method());
    }

    static Inject decision() {
        return injectOn(ChatMixin.class, "modl$decideChat");
    }

    static Inject delivery() {
        return injectOn(ChatDeliveryMixin.class, "modl$chatDelivered");
    }

    private static Inject injectOn(Class<?> mixin, String handler) {
        for (Method method : mixin.getDeclaredMethods()) {
            Inject inject = method.getAnnotation(Inject.class);
            if (inject != null && method.getName().equals(handler)) return inject;
        }
        throw new AssertionError(handler + " carries no @Inject");
    }
}
