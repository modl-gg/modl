package gg.modl.minecraft.replay.recording;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketThreadStateTest {
    private static final String CLASS_FILE = ".class";
    private static final int FEWEST_CLASSES = 40;

    @Test
    void noClassOfTheRecorderKeepsThreadLocalState() throws Exception {
        List<Class<?>> classes = recorderClasses();

        assertTrue(classes.contains(EntityPackets.class));
        assertTrue(classes.size() > FEWEST_CLASSES, classes.size() + " classes");
        for (Class<?> type : classes) {
            for (Field field : type.getDeclaredFields()) {
                assertFalse(ThreadLocal.class.isAssignableFrom(field.getType()), type.getName() + "." + field.getName());
            }
        }
    }

    private static List<Class<?>> recorderClasses() throws Exception {
        String packageName = EntityPackets.class.getPackageName();
        Path root = Path.of(EntityPackets.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        List<Class<?>> classes = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(root.resolve(packageName.replace('.', '/')), "*" + CLASS_FILE)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                classes.add(Class.forName(packageName + "." + name.substring(0, name.length() - CLASS_FILE.length()), false,
                        EntityPackets.class.getClassLoader()));
            }
        }
        return classes;
    }

    @Test
    void everyRecordIsEncodedIntoItsOwnWriter() {
        RecordWriter first = RecordEncoder.entityHead(1, 7, 90F);
        RecordWriter second = RecordEncoder.entityHead(2, 8, 45F);

        assertNotSame(first, second);
        assertEquals(first.length(), second.length());
        assertFalse(Arrays.equals(Arrays.copyOf(first.bytes(), first.length()), Arrays.copyOf(second.bytes(), second.length())));
    }
}
