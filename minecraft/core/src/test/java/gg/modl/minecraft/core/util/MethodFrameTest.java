package gg.modl.minecraft.core.util;

import org.junit.jupiter.api.Test;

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

    private static StackTraceElement frame(String className, String method) {
        return new StackTraceElement(className, method, null, -1);
    }

    private static StackTraceElement[] stack(StackTraceElement... frames) {
        return frames;
    }
}
