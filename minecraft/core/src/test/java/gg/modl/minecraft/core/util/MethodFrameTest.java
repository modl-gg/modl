package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MethodFrameTest {
    private static final MethodFrame DISPATCH = MethodFrame.of("com.example.Manager", "dispatch");
    private static final MethodFrame LOOP = MethodFrame.of("com.example.Launcher", "main");

    @Test
    void aFrameMatchesOnlyItsClassAndMethod() {
        assertTrue(DISPATCH.matches(frame("com.example.Manager", "dispatch")));
        assertFalse(DISPATCH.matches(frame("com.example.Manager", "dispatchLater")));
        assertFalse(DISPATCH.matches(frame("com.example.Manager$1", "dispatch")));
    }

    @Test
    void aCallerMustCallTheMethodDirectly() {
        assertTrue(DISPATCH.isCalledBy(stack(frame("com.example.Manager", "dispatch"), frame("com.example.Launcher", "main")), LOOP));
        assertFalse(DISPATCH.isCalledBy(stack(frame("com.example.Manager", "dispatch"), frame("com.example.Plugin", "onEnable"),
                frame("com.example.Launcher", "main")), LOOP));
        assertFalse(DISPATCH.isCalledBy(stack(frame("com.example.Launcher", "main"), frame("com.example.Manager", "dispatch")), LOOP));
    }

    @Test
    void aMethodIsOnTheStackAtAnyDepth() {
        assertTrue(LOOP.isOn(stack(frame("com.example.Manager", "dispatch"), frame("com.example.Launcher", "main"))));
        assertFalse(LOOP.isOn(stack(frame("com.example.Manager", "dispatch"))));
    }

    @Test
    void aDeclaredMethodIsFoundInTheGivenClasses() {
        ClassLoader classes = MethodFrameTest.class.getClassLoader();

        assertTrue(MethodFrame.of(Thread.class.getName(), "run").declaredIn(classes));
        assertFalse(MethodFrame.of(Thread.class.getName(), "walk").declaredIn(classes));
        assertFalse(MethodFrame.of("com.example.Missing", "run").declaredIn(classes));
    }

    @Test
    void aTypeMatchesAnyOfItsMethodsInItsPackage() {
        MethodFrame commands = MethodFrame.anyMethodOf("net.minecraft.commands", "Commands");

        assertTrue(commands.matches(frame("net.minecraft.commands.Commands", "performCommand")));
        assertTrue(commands.matches(frame("net.minecraft.commands.Commands", "lambda$perform$1")));
        assertFalse(commands.matches(frame("net.minecraft.commands.arguments.Commands", "performCommand")));
        assertFalse(commands.matches(frame("net.minecraft.commands.Commands$1", "run")));
        assertFalse(commands.matches(frame("net.minecraft.commands.CommandsExtra", "run")));
    }

    @Test
    void subpackagesAndNestedTypesMatchOnlyWhenAsked() {
        MethodFrame sign = MethodFrame.anyMethodOf("net.minecraft", "SignBlockEntity").orSubpackages().orNestedTypes();

        assertTrue(sign.matches(frame("net.minecraft.world.level.block.entity.SignBlockEntity", "executeClickCommands")));
        assertTrue(sign.matches(frame("net.minecraft.world.level.block.entity.SignBlockEntity$1", "run")));
        assertFalse(sign.matches(frame("net.minecraftforge.SignBlockEntity", "run")));
        assertFalse(sign.matches(frame("com.example.SignBlockEntity", "run")));
    }

    @Test
    void lambdasCanBeExcluded() {
        MethodFrame server = MethodFrame.anyMethodOf("net.minecraft", "DedicatedServer").orSubpackages().exceptLambdas();

        assertTrue(server.matches(frame("net.minecraft.server.v1_8_R3.DedicatedServer", "aO")));
        assertFalse(server.matches(frame("net.minecraft.server.dedicated.DedicatedServer", "lambda$runCommand$3")));
    }

    @Test
    void aTypeMovedToAnotherPackageKeepsItsName() {
        MethodFrame sign = MethodFrame.anyMethodOf("net.minecraft.world.level.block.entity", "TileEntitySign");

        assertTrue(sign.inPackage("net.minecraft.server.v1_8_R3").matches(frame("net.minecraft.server.v1_8_R3.TileEntitySign", "b")));
        assertFalse(sign.inPackage("net.minecraft.server.v1_8_R3").matches(frame(
                "net.minecraft.world.level.block.entity.TileEntitySign", "b")));
    }

    @Test
    void aTypeIsDeclaredWhenItLoadsAndAMethodWhenTheTypeDeclaresIt() {
        ClassLoader classes = MethodFrameTest.class.getClassLoader();

        assertTrue(MethodFrame.anyMethodOf("java.lang", "Thread").declaredIn(classes));
        assertFalse(MethodFrame.anyMethodOf("java.lang", "Missing").declaredIn(classes));
        assertTrue(MethodFrame.of("java.lang.Thread", "run").declaredBy(Thread.class));
        assertTrue(MethodFrame.of("java.Thread", "run").orSubpackages().declaredBy(Thread.class));
        assertFalse(MethodFrame.of("java.Thread", "run").declaredBy(Thread.class));
        assertFalse(MethodFrame.of("java.lang.Thread", "run").declaredBy(null));
    }

    @Test
    void theIndexIsTheInnermostMatch() {
        StackTraceElement[] frames = stack(frame("com.example.Plugin", "run"), frame("com.example.Manager", "dispatch"),
                frame("com.example.Manager", "dispatch"));

        assertEquals(1, DISPATCH.indexIn(frames));
        assertEquals(-1, MethodFrame.of("com.example.Missing", "run").indexIn(frames));
    }

    private static StackTraceElement frame(String className, String method) {
        return new StackTraceElement(className, method, null, -1);
    }

    private static StackTraceElement[] stack(StackTraceElement... frames) {
        return frames;
    }
}
