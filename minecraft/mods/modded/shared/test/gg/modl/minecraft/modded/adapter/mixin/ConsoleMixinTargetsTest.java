package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.At;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static gg.modl.minecraft.modded.adapter.mixin.TargetBytecode.CONSOLE_READER;
import static gg.modl.minecraft.modded.adapter.mixin.TargetBytecode.DEDICATED_SERVER;
import static gg.modl.minecraft.modded.adapter.mixin.TargetBytecode.callsIn;
import static gg.modl.minecraft.modded.adapter.mixin.TargetBytecode.superNameOf;

class ConsoleMixinTargetsTest {

    @Test
    void theVanillaConsoleReaderHandsEveryLineItReadsToTheConsoleQueue() throws IOException {
        List<String> calls = callsIn(CONSOLE_READER, "run");

        assertTrue(calls.containsAll(wrappedCalls(ConsoleReaderMixin.class, "run")), calls.toString());
        assertTrue(calls.stream().anyMatch(call -> call.startsWith(DEDICATED_SERVER + ";handleConsoleInput(")), calls.toString());
        assertEquals("java/lang/Thread", superNameOf(CONSOLE_READER));
    }

    @Test
    void everyQueuedConsoleLineRunsThroughTheWrappedCommandCall() throws IOException {
        List<String> calls = callsIn(DEDICATED_SERVER, "handleConsoleInputs");

        assertTrue(calls.containsAll(wrappedCalls(ConsoleInputMixin.class, "handleConsoleInputs")), calls.toString());
    }

    private static List<String> wrappedCalls(Class<?> mixin, String targetMethod) {
        List<String> targets = new ArrayList<>();
        for (Method hook : mixin.getDeclaredMethods()) {
            WrapOperation wrap = hook.getAnnotation(WrapOperation.class);
            if (wrap == null) continue;
            assertEquals(List.of(targetMethod), List.of(wrap.method()), hook.getName());
            for (At at : wrap.at()) targets.add(at.target().substring(1));
        }
        assertFalse(targets.isEmpty(), mixin.getName());
        return targets;
    }
}
