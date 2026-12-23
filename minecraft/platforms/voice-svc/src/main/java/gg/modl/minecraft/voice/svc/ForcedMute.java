package gg.modl.minecraft.voice.svc;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import gg.modl.minecraft.core.util.PublicMethods;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.UUID;

final class ForcedMute {
    static final String METHOD_NAME = "setForceMuted";

    private final @Nullable Method method;

    ForcedMute(Class<?> apiType) {
        this.method = PublicMethods.instanceWithParameters(apiType, METHOD_NAME, VoicechatPlugin.class, UUID.class,
                boolean.class).orElse(null);
    }

    static ForcedMute probe() {
        return new ForcedMute(VoicechatServerApi.class);
    }

    boolean available() {
        return method != null;
    }

    void set(Object api, Object bridge, UUID player, boolean muted) throws ReflectiveOperationException {
        Method setter = method;
        if (setter == null) return;
        try {
            setter.invoke(api, bridge, player, muted);
        } catch (InvocationTargetException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            throw failed;
        }
    }
}
