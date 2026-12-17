package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static gg.modl.minecraft.modded.adapter.mixin.TargetBytecode.CONSOLE_READER;
import static gg.modl.minecraft.modded.adapter.mixin.TargetBytecode.DEDICATED_SERVER;
import static gg.modl.minecraft.modded.adapter.mixin.TargetBytecode.firstCall;

abstract class TerminalMixinTargets {
    private static final String TRIM = "java/lang/String;trim()Ljava/lang/String;";

    private final String handler;
    private final Class<?> mixin;

    TerminalMixinTargets(Class<?> handler, Class<?> mixin) {
        this.handler = TargetBytecode.internalName(handler);
        this.mixin = mixin;
    }

    @Test
    void theConsoleReaderHandsATerminalToTheLoadersHandler() throws IOException {
        List<String> calls = TargetBytecode.callsIn(CONSOLE_READER, "run");

        assertTrue(calls.stream().anyMatch(call -> call.startsWith(handler + ";handleCommands(")), calls.toString());
    }

    @Test
    void everyTerminalLineIsMarkedThenTrimmedAndQueuedAsTheSameText() throws IOException {
        WrapOperation wrap = wrapIn(mixin);
        assertEquals(List.of("handleCommands"), List.of(wrap.method()));
        List<String> calls = TargetBytecode.callsIn(handler, "handleCommands");
        int read = calls.indexOf(wrap.at()[0].target().substring(1));
        int trimmed = calls.indexOf(TRIM);
        int queued = firstCall(calls, DEDICATED_SERVER + ";handleConsoleInput(");

        assertTrue(read >= 0 && read < trimmed && trimmed < queued, calls.toString());
        assertEquals(calls.lastIndexOf(wrap.at()[0].target().substring(1)), read, calls.toString());
    }

    private static WrapOperation wrapIn(Class<?> mixin) {
        for (Method hook : mixin.getDeclaredMethods()) {
            WrapOperation wrap = hook.getAnnotation(WrapOperation.class);
            if (wrap != null) return wrap;
        }
        throw new AssertionError(mixin.getName() + " wraps no call");
    }
}
