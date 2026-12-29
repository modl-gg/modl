package gg.modl.minecraft.modded.adapter.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;

final class TargetBytecode {
    static final String DEDICATED_SERVER = internalName(DedicatedServer.class);
    static final String CONSOLE_READER = DEDICATED_SERVER + "$1";

    private TargetBytecode() {
    }

    static int firstCall(List<String> calls, String prefix) {
        for (int index = 0; index < calls.size(); index++) {
            if (calls.get(index).startsWith(prefix)) return index;
        }
        throw new AssertionError(prefix + " is not called in " + calls);
    }

    static String internalName(Class<?> type) {
        return type.getName().replace('.', '/');
    }

    static List<String> callsIn(String type, String method) throws IOException {
        List<String> calls = new ArrayList<>();
        callsByMethod(type).forEach((name, called) -> {
            if (name.startsWith(method + "(")) calls.addAll(called);
        });
        return calls;
    }

    static Map<String, List<String>> callsByMethod(String type) throws IOException {
        Map<String, List<String>> calls = new LinkedHashMap<>();
        reader(type).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                List<String> called = calls.computeIfAbsent(name + descriptor, key -> new ArrayList<>());
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String target, String targetDescriptor, boolean onInterface) {
                        called.add(owner + ";" + target + targetDescriptor);
                    }
                };
            }
        }, ClassReader.SKIP_FRAMES);
        return calls;
    }

    static boolean refersTo(String type, String target) throws IOException {
        boolean[] found = new boolean[1];
        reader(type).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String called, String calledDescriptor, boolean onInterface) {
                        found[0] |= target.equals(called + calledDescriptor);
                    }

                    @Override
                    public void visitInvokeDynamicInsn(String called, String calledDescriptor, Handle bootstrap, Object... arguments) {
                        for (Object argument : arguments) {
                            if (argument instanceof Handle handle) found[0] |= target.equals(handle.getName() + handle.getDesc());
                        }
                    }
                };
            }
        }, ClassReader.SKIP_FRAMES);
        return found[0];
    }

    static String superNameOf(String type) throws IOException {
        return reader(type).getSuperName();
    }

    private static ClassReader reader(String type) throws IOException {
        try (InputStream bytes = MinecraftServer.class.getClassLoader().getResourceAsStream(type + ".class")) {
            assertNotNull(bytes, type);
            return new ClassReader(bytes);
        }
    }
}
