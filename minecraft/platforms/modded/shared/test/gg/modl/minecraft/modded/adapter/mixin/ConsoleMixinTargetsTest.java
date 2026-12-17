package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.dedicated.DedicatedServer;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.injection.At;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleMixinTargetsTest {
    private static final String DEDICATED_SERVER = DedicatedServer.class.getName().replace('.', '/');
    private static final String CONSOLE_READER = DEDICATED_SERVER + "$1";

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

    private static List<String> callsIn(String type, String method) throws IOException {
        List<String> calls = new ArrayList<>();
        reader(type).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                if (!name.equals(method)) return null;
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String called, String calledDescriptor, boolean onInterface) {
                        calls.add(owner + ";" + called + calledDescriptor);
                    }
                };
            }
        }, ClassReader.SKIP_FRAMES);
        return calls;
    }

    private static String superNameOf(String type) throws IOException {
        return reader(type).getSuperName();
    }

    private static ClassReader reader(String type) throws IOException {
        try (InputStream bytes = DedicatedServer.class.getClassLoader().getResourceAsStream(type + ".class")) {
            assertNotNull(bytes, type);
            return new ClassReader(bytes);
        }
    }
}
