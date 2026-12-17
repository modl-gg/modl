package gg.modl.backend.infrastructure.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.benmanes.caffeine.cache.Caffeine;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.asm.ClassReader;
import org.springframework.asm.ClassVisitor;
import org.springframework.asm.Handle;
import org.springframework.asm.MethodVisitor;
import org.springframework.asm.SpringAsmInfo;

class CommonPoolBoundaryTest {
    private static final String EXECUTOR = "Ljava/util/concurrent/Executor;";
    private static final String CAFFEINE = "com/github/benmanes/caffeine/cache/Caffeine";
    private static final String CACHES = Caches.class.getName().replace('.', '/');

    @Test
    void backendCodeNeverSchedulesWorkOnTheCommonPool() throws IOException, URISyntaxException {
        Path classes = Path.of(Caches.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Set<String> found = new TreeSet<>();
        try (Stream<Path> files = Files.walk(classes)) {
            files.filter(file -> file.toString().endsWith(".class")).forEach(file -> found.addAll(commonPoolUses(read(file))));
        }

        assertEquals(Set.of(), found);
    }

    @Test
    void theScanFindsEveryWayIntoTheCommonPool() {
        Set<String> found = commonPoolUses(classBytes(Offender.class));

        assertEquals(Set.of(
            "Offender calls java/util/concurrent/ForkJoinPool.commonPool",
            "Offender calls java/util/concurrent/CompletableFuture.supplyAsync",
            "Offender calls java/util/concurrent/CompletableFuture.runAsync",
            "Offender calls java/util/concurrent/CompletableFuture.thenApplyAsync",
            "Offender calls java/util/concurrent/CompletableFuture.delayedExecutor",
            "Offender calls java/util/List.parallelStream",
            "Offender calls java/util/stream/Stream.parallel",
            "Offender calls java/util/Arrays.parallelSort",
            "Offender calls java/util/concurrent/ConcurrentHashMap.forEach",
            "Offender calls com/github/benmanes/caffeine/cache/Caffeine.newBuilder"), found);
    }

    @Test
    void workGivenAnExecutorIsAllowed() {
        assertEquals(Set.of(), commonPoolUses(classBytes(Compliant.class)));
    }

    private static Set<String> commonPoolUses(byte[] bytes) {
        ClassReader reader = new ClassReader(bytes);
        String caller = reader.getClassName();
        String simpleName = caller.substring(caller.lastIndexOf('$') + 1);
        Set<String> found = new TreeSet<>();
        reader.accept(new ClassVisitor(SpringAsmInfo.ASM_VERSION) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                return new MethodVisitor(SpringAsmInfo.ASM_VERSION) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
                        record(owner, name, descriptor);
                    }

                    @Override
                    public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap, Object... arguments) {
                        Arrays.stream(arguments)
                            .filter(Handle.class::isInstance)
                            .map(Handle.class::cast)
                            .forEach(handle -> record(handle.getOwner(), handle.getName(), handle.getDesc()));
                    }

                    private void record(String owner, String name, String descriptor) {
                        if (reachesCommonPool(caller, owner, name, descriptor)) {
                            found.add(simpleName + " calls " + owner + "." + name);
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG);
        return found;
    }

    private static boolean reachesCommonPool(String caller, String owner, String name, String descriptor) {
        return switch (owner) {
            case "java/util/concurrent/ForkJoinPool" -> name.equals("commonPool");
            case "java/util/concurrent/CompletableFuture" ->
                (name.endsWith("Async") || name.equals("delayedExecutor")) && !parameters(descriptor).contains(EXECUTOR);
            case "java/util/Arrays" -> name.startsWith("parallel");
            case "java/util/concurrent/ConcurrentHashMap" -> descriptor.startsWith("(J");
            case CAFFEINE -> (name.equals("newBuilder") || name.equals("from")) && !caller.equals(CACHES);
            default -> name.equals("parallelStream") || (name.equals("parallel") && owner.startsWith("java/util/stream/"));
        };
    }

    private static String parameters(String descriptor) {
        return descriptor.substring(0, descriptor.indexOf(')'));
    }

    private static byte[] read(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] classBytes(Class<?> type) {
        String resource = type.getName().replace('.', '/') + ".class";
        try (InputStream in = type.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("No class file for " + type.getName());
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static final class Offender {
        List<Object> use(List<String> names, ConcurrentHashMap<String, String> map, int[] numbers) {
            Runnable task = () -> { };
            Supplier<CompletableFuture<Void>> later = () -> CompletableFuture.runAsync(task);
            Arrays.parallelSort(numbers);
            map.forEach(1L, (key, value) -> { });
            return List.of(
                ForkJoinPool.commonPool(),
                CompletableFuture.supplyAsync(() -> "a"),
                later.get().thenApplyAsync(ignored -> 1),
                CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS),
                names.parallelStream().count(),
                Stream.of("a").parallel().count(),
                Caffeine.newBuilder());
        }
    }

    static final class Compliant {
        List<Object> use(Executor executor, List<String> names, ConcurrentHashMap<String, String> map) {
            map.forEach((key, value) -> { });
            return List.of(
                CompletableFuture.supplyAsync(() -> "a", executor).thenApplyAsync(value -> value, executor),
                CompletableFuture.runAsync(() -> { }, executor),
                CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS, executor),
                names.stream().count(),
                Caches.newBuilder());
        }
    }
}
