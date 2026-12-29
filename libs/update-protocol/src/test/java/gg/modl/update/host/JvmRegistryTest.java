package gg.modl.update.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class JvmRegistryTest {
    @Test
    void theFirstValueSharedUnderAKeyWins() {
        JvmRegistry registry = new JvmRegistry("gg.modl:type=JvmRegistryTest,name=first", "test");
        AtomicLong first = new AtomicLong(1);

        assertSame(first, registry.shared("key", first));
        assertSame(first, registry.shared("key", new AtomicLong(2)));
    }

    @Test
    void twoInstancesWithTheSameNameShareEntries() {
        AtomicLong value = new AtomicLong();
        new JvmRegistry("gg.modl:type=JvmRegistryTest,name=same", "test").shared("key", value);

        assertSame(value, new JvmRegistry("gg.modl:type=JvmRegistryTest,name=same", "test").shared("key", new AtomicLong()));
    }

    @Test
    void registriesWithDifferentNamesAreSeparate() {
        AtomicLong left = new JvmRegistry("gg.modl:type=JvmRegistryTest,name=left", "test").shared("key", new AtomicLong());

        assertNotSame(left, new JvmRegistry("gg.modl:type=JvmRegistryTest,name=right", "test").shared("key", new AtomicLong()));
    }

    @Test
    void anotherCopyOfTheLibraryReachesTheSameEntries() throws Exception {
        String name = "gg.modl:type=JvmRegistryTest,name=copies";
        AtomicLong value = new AtomicLong(7);
        new JvmRegistry(name, "test").shared("key", value);
        URL classes = JvmRegistry.class.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader other = new URLClassLoader(new URL[] {classes}, ClassLoader.getPlatformClassLoader())) {
            Class<?> otherRegistry = other.loadClass(JvmRegistry.class.getName());
            assertNotSame(JvmRegistry.class, otherRegistry);
            Constructor<?> create = otherRegistry.getConstructor(String.class, String.class);
            Method shared = otherRegistry.getMethod("shared", String.class, Object.class);

            assertSame(value, shared.invoke(create.newInstance(name, "test"), "key", new AtomicLong()));
        }
    }

    @Test
    void hostLocksKeepTheirRegistryNameAndOperation() {
        assertEquals("gg.modl:type=HostLocks", HostLocks.REGISTRY_NAME);
        assertEquals("putIfAbsent", HostLocks.REGISTRY_OPERATION);
    }

    @Test
    void aValueOfANonJdkClassIsRefused() {
        JvmRegistry registry = new JvmRegistry("gg.modl:type=JvmRegistryTest,name=types", "test");

        assertThrows(IllegalArgumentException.class, () -> registry.shared("key", new ModlValue()));
        assertSame(registry.shared("key", new AtomicLong()), registry.shared("key", new AtomicLong()));
    }

    private static final class ModlValue {
    }

    @Test
    void anInvalidNameIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new JvmRegistry("not a name", "test"));
    }
}
