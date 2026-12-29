package gg.modl.backend.cli;

import static gg.modl.backend.database.jooq.Tables.AUDIT_LOGS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import gg.modl.backend.support.sql.SqlTestDatabase;
import gg.modl.backend.support.sql.TestDialects;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.update.TestReleases;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ReleaseKeys;
import gg.modl.update.state.TransactionKind;
import gg.modl.update.state.UpdateFiles;
import gg.modl.update.state.UpdatePhase;
import gg.modl.update.state.UpdateTransaction;
import gg.modl.update.version.ReleaseVersion;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpdateCommandTest {
    private static final ReleaseBuild BUILD = ReleaseBuild.of(ReleaseVersion.parse("3.0.0"), ReleaseVersion.parse("3.0.0"));
    private static final String TARGET = "3.0.1";

    @TempDir
    Path dataDirectory;

    private final TestReleases signer = TestReleases.create();
    private final Map<String, byte[]> served = new ConcurrentHashMap<>();
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final Map<String, Object> environment = new HashMap<>();
    private HttpServer github;

    @BeforeEach
    void start() throws IOException {
        github = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        github.createContext("/", this::answer);
        github.start();
        environment.put("modl.data-dir", dataDirectory.toString());
        environment.put("modl.database.url", "");
        environment.put("MODL_STORAGE", "");
        environment.put("MODL_UPDATE_BASE_URL", "http://127.0.0.1:" + github.getAddress().getPort() + "/releases");
    }

    @AfterEach
    void stop() {
        github.stop(0);
    }

    @Test
    void aSupervisedJarStagesTheVerifiedReleaseAndAuditsIt() throws Exception {
        byte[] jar = offer(TARGET);
        SqlTestDatabase.start(TestDialects.SQLITE, dataDirectory).close();

        run(true);

        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction staged = files.readPending();
        assertThat(staged.kind()).isEqualTo(TransactionKind.JAR);
        assertThat(staged.phase()).isEqualTo(UpdatePhase.STAGED);
        assertThat(staged.to()).isEqualTo(ReleaseVersion.parse(TARGET));
        assertThat(Files.readAllBytes(files.resolve(staged.toArtifact()))).isEqualTo(jar);
        assertThat(files.envelope(ReleaseVersion.parse(TARGET))).isRegularFile();
        assertThat(printed()).contains("Downloading modl 3.0.1: 100%").contains("Downloaded modl 3.0.1. Start modl as usual");
        try (SqlTestDatabase database = SqlTestDatabase.start(TestDialects.SQLITE, dataDirectory)) {
            assertThat(database.dsl().select(AUDIT_LOGS.SOURCE, AUDIT_LOGS.DESCRIPTION).from(AUDIT_LOGS).fetch()
                .map(row -> row.value1() + ": " + row.value2()))
                .contains(UpdateCommand.REQUESTED_BY + ": Update from modl 3.0.0 to 3.0.1 started");
        }
    }

    @Test
    void checkOnlyReportsTheReleaseAndStagesNothing() throws Exception {
        offer(TARGET);

        run(true, "--check");

        assertThat(printed()).contains("modl 3.0.1 is available (this is modl 3.0.0)");
        assertThat(new UpdateFiles(dataDirectory).readPending()).isNull();
    }

    @Test
    void dockerIsToldToPullTheImageInstead() {
        offer(TARGET);
        environment.put("MODL_DEPLOYMENT", "docker");

        assertThatThrownBy(() -> run(true)).isInstanceOf(CliFailureException.class).hasMessageContaining("MODL_IMAGE_TAG=");
        assertThat(Files.exists(dataDirectory.resolve("updates"))).isFalse();
    }

    @Test
    void anUnmanagedStartIsToldToReplaceModlByHand() {
        offer(TARGET);

        assertThatThrownBy(() -> run(false)).isInstanceOf(CliFailureException.class)
            .hasMessageContaining("Replace modl with modl 3.0.1");
    }

    @Test
    void anotherMinorVersionIsOnlyStagedWhenItIsNamed() throws Exception {
        offer("3.1.0");
        SqlTestDatabase.start(TestDialects.SQLITE, dataDirectory).close();
        String consequence = "With modl 3.1.0, players cannot join until each Minecraft server has downloaded the new version and restarted.";

        assertThatThrownBy(() -> run(true)).isInstanceOf(CliFailureException.class)
            .hasMessageEndingWith("run: java -jar modl-server.jar update --version 3.1.0");
        assertThat(printed()).contains(consequence).doesNotContain("Downloading");
        assertThat(new UpdateFiles(dataDirectory).readPending()).isNull();

        out.reset();
        run(true, "--version", "3.1.0");
        assertThat(new UpdateFiles(dataDirectory).readPending().to()).isEqualTo(ReleaseVersion.parse("3.1.0"));
        assertThat(printed()).startsWith(consequence).contains("Downloaded modl 3.1.0");
    }

    @Test
    void anUnfinishedUpdateIsNeverReplaced() throws Exception {
        offer(TARGET);
        SqlTestDatabase.start(TestDialects.SQLITE, dataDirectory).close();
        UpdateFiles files = new UpdateFiles(dataDirectory);
        UpdateTransaction unfinished = UpdateTransaction.builder("earlier", TransactionKind.JAR, BUILD.version(),
            ReleaseVersion.parse(TARGET), Instant.EPOCH).build();
        files.writePending(unfinished);

        assertThatThrownBy(() -> run(true)).isInstanceOf(CliFailureException.class).hasMessageContaining("is not finished yet");
        assertThat(files.readPending()).isEqualTo(unfinished);
    }

    @Test
    void aDamagedUpdateStateIsNamed() throws Exception {
        offer(TARGET);
        SqlTestDatabase.start(TestDialects.SQLITE, dataDirectory).close();
        UpdateFiles files = new UpdateFiles(dataDirectory);
        Files.createDirectories(files.root());
        Files.writeString(files.pendingFile(), "{", StandardCharsets.UTF_8);

        assertThatThrownBy(() -> run(true)).isInstanceOf(CliFailureException.class).hasMessageContaining("cannot be read");
    }

    @Test
    void aBuildWithoutReleaseKeysOffersNothing() {
        UpdateCommand command = new UpdateCommand(ReleaseKeys.parse(""), BUILD, () -> true);

        assertThatThrownBy(() -> command.run(CliArguments.parse(new String[] {"update"}, command.options(), command.flags()), context()))
            .isInstanceOf(CliFailureException.class).hasMessageContaining("carries no release keys");
    }

    @Test
    void verifyChecksTheSignatureAndEveryListedFile() throws Exception {
        ReleaseVersion version = ReleaseVersion.parse(TARGET);
        Path release = Files.createDirectories(dataDirectory.resolve("release"));
        Map<ArtifactKind, byte[]> contents = new EnumMap<>(ArtifactKind.class);
        for (ArtifactKind kind : ArtifactKind.values()) {
            contents.put(kind, kind.name().getBytes(StandardCharsets.UTF_8));
            Files.write(release.resolve(kind.fileName(version)), contents.get(kind));
        }
        Path envelope = release.resolve("modl-release.json");
        Files.write(envelope, signer.envelope(TestReleases.manifest(TARGET, contents)));
        UpdateCommand command = new UpdateCommand(signer.keys(), BUILD, () -> true);
        String[] verify = {"update", "--verify", envelope.toString(), "--files", release.toString()};

        command.run(CliArguments.parse(verify, command.options(), command.flags()), context());

        assertThat(printed()).contains("Verified modl 3.0.1 signed with key " + signer.keyId());
        Files.write(release.resolve(ArtifactKind.SERVER.fileName(version)), new byte[] {0});
        assertThatThrownBy(() -> command.run(CliArguments.parse(verify, command.options(), command.flags()), context()))
            .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> new UpdateCommand(TestReleases.create().keys(), BUILD, () -> true)
            .run(CliArguments.parse(verify, command.options(), command.flags()), context()))
            .isInstanceOf(CliFailureException.class).hasMessageContaining("does not verify");
    }

    private byte[] offer(String version) {
        byte[] jar = ("modl " + version).getBytes(StandardCharsets.UTF_8);
        byte[] envelope = signer.envelope(TestReleases.manifest(version, Map.of(ArtifactKind.SERVER, jar)));
        served.put("/releases/latest/download/modl-release.json", envelope);
        served.put("/releases/download/v" + version + "/modl-release.json", envelope);
        served.put("/releases/download/v" + version + "/" + ArtifactKind.SERVER.fileName(ReleaseVersion.parse(version)), jar);
        return jar;
    }

    private void run(boolean runsFromJar, String... options) throws Exception {
        UpdateCommand command = new UpdateCommand(signer.keys(), BUILD, () -> runsFromJar);
        String[] args = new String[options.length + 1];
        args[0] = "update";
        System.arraycopy(options, 0, args, 1, options.length);
        command.run(CliArguments.parse(args, command.options(), command.flags()), context());
    }

    private CliContext context() {
        return new CliContext(CliSettings.resolve(environment), new PrintStream(out, true, StandardCharsets.UTF_8), Clock.systemUTC());
    }

    private String printed() {
        return out.toString(StandardCharsets.UTF_8);
    }

    private void answer(HttpExchange exchange) throws IOException {
        byte[] body = served.get(exchange.getRequestURI().getPath());
        try (exchange) {
            if (body == null) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream response = exchange.getResponseBody()) {
                response.write(body);
            }
        }
    }
}
