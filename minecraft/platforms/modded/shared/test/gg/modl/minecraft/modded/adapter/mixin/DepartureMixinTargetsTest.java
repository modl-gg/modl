package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.List;

import static gg.modl.minecraft.modded.adapter.mixin.TargetBytecode.firstCall;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DepartureMixinTargetsTest {
    private static final String LISTENER = TargetBytecode.internalName(ServerGamePacketListenerImpl.class);

    @Test
    void thePlayerLeavesAfterTheQuitBroadcastAndBeforeThePlayerListForgetsThePlayer() throws IOException {
        Inject left = annotationOn("modl$left", Inject.class);
        WrapWithCondition announced = annotationOn("modl$announceQuit", WrapWithCondition.class);
        String method = left.method()[0];
        List<String> calls = TargetBytecode.callsIn(LISTENER, method);
        String broadcast = targetOf(announced.at());
        String removal = targetOf(left.at());

        assertEquals(List.of(method), List.of(announced.method()));
        assertEquals(1, calls.stream().filter(broadcast::equals).count(), calls.toString());
        assertEquals(1, calls.stream().filter(removal::equals).count(), calls.toString());
        assertTrue(firstCall(calls, broadcast) < firstCall(calls, removal), calls.toString());
    }

    @Test
    void thePlayerLeavesJustBeforeThePlayerListRemovesThePlayer() {
        At at = annotationOn("modl$left", Inject.class).at()[0];

        assertEquals("INVOKE", at.value());
        assertEquals(At.Shift.NONE, at.shift());
    }

    private static String targetOf(At[] at) {
        assertEquals(1, at.length);
        return at[0].target().substring(1);
    }

    private static <A extends Annotation> A annotationOn(String handler, Class<A> type) {
        for (Method method : DepartureMixin.class.getDeclaredMethods()) {
            A annotation = method.getAnnotation(type);
            if (annotation != null && method.getName().equals(handler)) return annotation;
        }
        throw new AssertionError(handler + " carries no @" + type.getSimpleName());
    }
}
