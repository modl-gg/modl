package gg.modl.minecraft.neoforge;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class DeclaredMixinTargets {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String CLASS_TARGETS = "value";
    private static final String NAMED_TARGETS = "targets";

    private DeclaredMixinTargets() {
    }

    static List<String> of(String mixinPackage, List<String> mixins) {
        String prefix = mixinPackage.endsWith(".") ? mixinPackage : mixinPackage + ".";
        List<String> targets = new ArrayList<>();
        for (String mixin : mixins) targets.addAll(declaredBy(classBytes(prefix + mixin)));
        return targets;
    }

    static List<String> declaredBy(byte[] mixinClass) {
        ClassNode node = new ClassNode();
        new ClassReader(mixinClass).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        List<String> targets = new ArrayList<>();
        List<AnnotationNode> annotations = node.invisibleAnnotations == null ? Collections.emptyList() : node.invisibleAnnotations;
        for (AnnotationNode annotation : annotations) {
            if (MIXIN.equals(annotation.desc) && annotation.values != null) targets.addAll(targetsOf(annotation.values));
        }
        if (targets.isEmpty()) throw new IllegalStateException(node.name + " is not a mixin with targets");
        return targets;
    }

    private static List<String> targetsOf(List<Object> values) {
        List<String> targets = new ArrayList<>();
        for (int index = 0; index + 1 < values.size(); index += 2) {
            Object key = values.get(index);
            Object value = values.get(index + 1);
            if (!(value instanceof List<?> elements)) continue;
            for (Object element : elements) {
                if (CLASS_TARGETS.equals(key) && element instanceof Type type) targets.add(type.getClassName());
                if (NAMED_TARGETS.equals(key) && element instanceof String name) targets.add(name);
            }
        }
        return targets;
    }

    private static byte[] classBytes(String className) {
        String resource = "/" + className.replace('.', '/') + ".class";
        try (InputStream in = DeclaredMixinTargets.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException("modl's NeoForge mod lacks its mixin " + className);
            return in.readAllBytes();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
