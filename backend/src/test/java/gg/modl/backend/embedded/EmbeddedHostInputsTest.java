package gg.modl.backend.embedded;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.update.deployment.DeploymentDetector;
import gg.modl.backend.update.deployment.DeploymentProfile;
import gg.modl.backend.update.install.InstanceRestart.Mode;
import gg.modl.update.EmbeddedHostContract;
import gg.modl.update.SurfaceFixtures;
import gg.modl.update.TransactionKind;
import gg.modl.update.UpdateEligibility.HostKind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.LongConsumer;
import org.junit.jupiter.api.Test;

class EmbeddedHostInputsTest {
    private static final String KEY = "0123456789abcdef";

    @Test
    void theBackendReadsEveryInputTheContractFixtureNames() {
        Map<String, Object> input = new HashMap<>();
        for (String line : SurfaceFixtures.lines(SurfaceFixtures.EMBEDDED_HOST_CONTRACT)) {
            String[] parts = line.split(" ");
            if (parts[0].equals("in")) {
                input.put(parts[1], sample(parts[2]));
            }
        }

        EmbeddedHostContract.Inputs inputs = EmbeddedHostContract.Inputs.read(input);
        DeploymentProfile profile = DeploymentDetector.resolve(DeploymentDetector.EMBEDDED, null, inputs);

        assertThat(profile.eligibilityHost().kind()).isEqualTo(HostKind.EMBEDDED_PLUGIN);
        assertThat(profile.updateKind()).contains(TransactionKind.EMBEDDED);
        assertThat(profile.restartMode()).isEqualTo(Mode.IN_PLACE);
        assertThat(EmbeddedServer.logDirectory(inputs)).isEqualTo("plugins/modl/server/logs");
    }

    @Test
    void aHostThatOffersOnlyTheRequiredInputsStartsWithoutUpdates() {
        Map<String, Object> input = new HashMap<>();
        for (String line : SurfaceFixtures.lines(SurfaceFixtures.EMBEDDED_HOST_CONTRACT)) {
            String[] parts = line.split(" ");
            if (parts[0].equals("in") && parts[3].equals("required")) {
                input.put(parts[1], sample(parts[2]));
            }
        }

        DeploymentProfile profile = DeploymentDetector.resolve(DeploymentDetector.EMBEDDED, null,
            EmbeddedHostContract.Inputs.read(input));

        assertThat(profile.eligibilityHost().kind()).isEqualTo(HostKind.UNMANAGED);
        assertThat(profile.restartMode()).isEqualTo(Mode.MANUAL);
    }

    private static Object sample(String type) {
        return switch (type) {
            case "java.util.Map" -> Map.of(EmbeddedServer.LOG_DIR_PROPERTY, "plugins/modl/server/logs");
            case "java.util.function.BiConsumer" -> (BiConsumer<String, String>) (level, message) -> {
            };
            case "java.util.function.LongConsumer" -> (LongConsumer) budget -> {
            };
            case "java.lang.String" -> "3.0.0";
            case "java.util.List" -> List.of(KEY);
            case "java.util.function.Function" -> (Function<String, CompletableFuture<Void>>) version ->
                CompletableFuture.completedFuture(null);
            case "java.lang.Runnable" -> (Runnable) () -> {
            };
            default -> throw new IllegalStateException("The contract names a type this test cannot fill: " + type);
        };
    }
}
