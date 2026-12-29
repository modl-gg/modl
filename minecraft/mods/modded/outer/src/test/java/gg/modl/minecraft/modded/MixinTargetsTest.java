package gg.modl.minecraft.modded;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MixinTargetsTest {
    @Test
    void everyTargetIsLoadedWithoutInitializingIt() {
        RecordingLoader loader = new RecordingLoader();

        MixinTargets.load(List.of("java.util.ArrayList", "java.lang.String"), loader);

        assertEquals(List.of("java.lang.String", "java.util.ArrayList"), loader.requested);
    }

    @Test
    void aTargetThatCannotBeLoadedStopsTheStart() {
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> MixinTargets.load(List.of("net.minecraft.server.Missing"), new RecordingLoader()));

        assertEquals("modl cannot load net.minecraft.server.Missing, a class its mixins change", failure.getMessage());
    }

    @Test
    void aMixinThatFailsToApplyStopsTheStart() {
        LinkageError applyFailure = new LinkageError("Mixin transformation of net.minecraft.server.Broken failed");
        ClassLoader failing = new ClassLoader(null) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) {
                throw applyFailure;
            }
        };

        assertSame(applyFailure, assertThrows(LinkageError.class, () -> MixinTargets.load(List.of("net.minecraft.server.Broken"), failing)));
    }

    @Test
    void noRecordedTargetsStopsTheStart() {
        assertThrows(IllegalStateException.class, () -> MixinTargets.load(Collections.emptyList(), new RecordingLoader()));
    }

    private static final class RecordingLoader extends ClassLoader {
        private final List<String> requested = new ArrayList<>();

        private RecordingLoader() {
            super(MixinTargetsTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            requested.add(name);
            return super.loadClass(name, resolve);
        }
    }
}
