package gg.modl.backend.update.launcher;

import gg.modl.update.TestReleases;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.KeyRevocations;
import gg.modl.update.state.ReleaseTrust;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

final class LauncherFixture {
    static final ReleaseVersion BASE = ReleaseVersion.parse("3.0.0");
    static final ReleaseVersion TARGET = ReleaseVersion.parse("3.0.1");
    static final String BASE_JAR = "modl-server-3.0.0.jar";
    static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");

    interface Child {
        ChildExit run(UpdateFiles files, @Nullable AttemptDeadline deadline) throws IOException;
    }

    final UpdateFiles files;
    final Path baseJar;
    final List<String> launched = new ArrayList<>();
    final List<List<String>> arguments = new ArrayList<>();
    private final TestReleases signer = TestReleases.create();
    private final TestReleases recovery = TestReleases.create();
    private final ByteArrayOutputStream console = new ByteArrayOutputStream();
    final List<Duration> pauses = new ArrayList<>();
    private final Deque<Child> children = new ArrayDeque<>();
    private boolean stopping;

    LauncherFixture(Path data) throws IOException {
        files = new UpdateFiles(data.resolve("data"));
        baseJar = data.resolve(BASE_JAR);
        Files.write(baseJar, new byte[] {1});
    }

    String stageTarget() throws IOException {
        byte[] jar = "modl 3.0.1".getBytes(StandardCharsets.UTF_8);
        String relative = files.relativeArtifact(TARGET, ArtifactKind.SERVER);
        Files.createDirectories(files.versionDirectory(TARGET));
        Files.write(files.resolve(relative), jar);
        Files.write(files.envelope(TARGET), signer.envelope(TestReleases.manifest(TARGET.toString(), Map.of(ArtifactKind.SERVER, jar))));
        return relative;
    }

    void revokeTheSigner() throws IOException {
        files.recordRevokedKeys(KeyRevocations.of(Map.of(signer.keyId(), Set.of(recovery.keyId()))));
    }

    UpdateTransaction staged() throws IOException {
        UpdateTransaction staged = UpdateTransaction.builder("attempt", TransactionKind.JAR, BASE, TARGET, NOW)
            .toArtifact(stageTarget())
            .databaseId("database-1")
            .build();
        files.writePending(staged);
        return staged;
    }

    LauncherFixture then(Child child) {
        children.add(child);
        return this;
    }

    LauncherFixture thenTheSupervisorIsStopped(Child child) {
        children.add((state, deadline) -> {
            ChildExit exit = child.run(state, deadline);
            stopping = true;
            return exit;
        });
        return this;
    }

    int supervise() {
        return launcher().superviseServer();
    }

    int runCommand() {
        return launcher().runCommand();
    }

    String console() {
        return console.toString(StandardCharsets.UTF_8);
    }

    private UpdateLauncher launcher() {
        ChildRunner runner = new ChildRunner() {
            @Override
            public ChildExit run(List<String> command, @Nullable AttemptDeadline deadline) throws IOException {
                Path jar = Path.of(command.get(0));
                launched.add(jar.equals(baseJar) ? BASE.toString() : versionOf(jar));
                arguments.add(command.subList(1, command.size()));
                Child child = children.poll();
                if (child == null) {
                    throw new IllegalStateException("The supervisor started a child nobody expected: " + launched);
                }
                return child.run(files, deadline);
            }

            @Override
            public boolean stopping() {
                return stopping;
            }
        };
        return new UpdateLauncher(files, BASE, ReleaseTrust.of(TestReleases.keys(signer, recovery), files), baseJar, runner,
            jar -> List.of(jar.toString()), new PrintStream(console, true, StandardCharsets.UTF_8), Clock.fixed(NOW, ZoneOffset.UTC),
            pauses::add);
    }

    private static String versionOf(Path jar) throws IOException {
        String content = new String(Files.readAllBytes(jar), StandardCharsets.UTF_8);
        return content.startsWith("modl ") ? content.substring("modl ".length()) : "unknown";
    }
}
