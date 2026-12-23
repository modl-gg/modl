package gg.modl.chat.text;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortableUnicodeTest {
    private static final Set<String> PORTABLE_CHARACTER_METHODS = new HashSet<>(Arrays.asList("charCount", "isHighSurrogate",
            "isLowSurrogate", "isSurrogate", "isSupplementaryCodePoint", "isValidCodePoint", "toChars", "toCodePoint", "valueOf",
            "charValue", "highSurrogate", "lowSurrogate", "codePointAt", "hashCode", "compare"));
    private static final Set<String> UNPORTABLE_STRING_METHODS = new HashSet<>(Arrays.asList("toLowerCase", "toUpperCase",
            "equalsIgnoreCase", "compareToIgnoreCase", "matches", "replaceAll", "replaceFirst", "split"));
    private static final List<String> UNPORTABLE_OWNERS = Arrays.asList("java/text/Normalizer", "java/util/regex/", "java/lang/Character$",
            "java/text/BreakIterator", "java/text/Collator");

    @Test
    void theEngineNeverAsksTheJdkAboutUnicode() throws IOException, URISyntaxException {
        Path classes = Paths.get(CharacterClasses.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        List<String> violations = new ArrayList<>();
        int scanned = 0;
        try (Stream<Path> files = Files.walk(classes)) {
            for (Path file : (Iterable<Path>) files.filter(path -> path.toString().endsWith(".class"))::iterator) {
                scanned++;
                try (InputStream in = Files.newInputStream(file)) {
                    new ClassReader(in).accept(new Scanner(classes.relativize(file).toString(), violations), ClassReader.SKIP_DEBUG);
                }
            }
        }

        assertTrue(scanned > 20);
        assertEquals(Collections.emptyList(), violations);
    }

    private static boolean isUnportable(String owner, String name, String descriptor) {
        for (String prefix : UNPORTABLE_OWNERS) {
            if (owner.startsWith(prefix)) {
                return true;
            }
        }
        if ("java/lang/Character".equals(owner)) {
            return !PORTABLE_CHARACTER_METHODS.contains(name);
        }
        if ("java/lang/String".equals(owner)) {
            return UNPORTABLE_STRING_METHODS.contains(name) || ("regionMatches".equals(name) && descriptor.startsWith("(Z"));
        }
        return false;
    }

    private static final class Scanner extends ClassVisitor {
        private final String file;
        private final List<String> violations;

        Scanner(String file, List<String> violations) {
            super(Opcodes.ASM9);
            this.file = file;
            this.violations = violations;
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
            String method = name;
            return new MethodVisitor(Opcodes.ASM9) {
                @Override
                public void visitMethodInsn(int opcode, String owner, String called, String calledDescriptor, boolean isInterface) {
                    if (isUnportable(owner, called, calledDescriptor)) {
                        violations.add(file + " " + method + " calls " + owner + "." + called);
                    }
                }
            };
        }
    }
}
