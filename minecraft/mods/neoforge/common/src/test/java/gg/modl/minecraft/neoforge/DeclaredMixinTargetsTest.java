package gg.modl.minecraft.neoforge;

import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.Mixin;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DeclaredMixinTargetsTest {
    @Test
    void classAndNamedTargetsAreBothDeclared() throws IOException {
        assertEquals(List.of("java.lang.String", "java.util.Map$Entry"), DeclaredMixinTargets.declaredBy(bytesOf(ClassAndNamed.class)));
    }

    @Test
    void mixinsAreReadFromTheirPackage() {
        assertEquals(List.of("java.lang.String", "java.util.Map$Entry"),
                DeclaredMixinTargets.of(DeclaredMixinTargetsTest.class.getPackageName(), List.of("DeclaredMixinTargetsTest$ClassAndNamed")));
    }

    @Test
    void aClassWithoutTargetsIsNotAMixin() {
        assertThrows(IllegalStateException.class, () -> DeclaredMixinTargets.declaredBy(bytesOf(NotAMixin.class)));
    }

    private static byte[] bytesOf(Class<?> type) throws IOException {
        try (InputStream in = type.getResourceAsStream("/" + type.getName().replace('.', '/') + ".class")) {
            if (in == null) throw new IOException(type.getName());
            return in.readAllBytes();
        }
    }

    @Mixin(value = String.class, targets = "java.util.Map$Entry")
    abstract static class ClassAndNamed {
    }

    abstract static class NotAMixin {
    }
}
