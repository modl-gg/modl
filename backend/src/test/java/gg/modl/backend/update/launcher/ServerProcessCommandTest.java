package gg.modl.backend.update.launcher;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.update.deployment.LauncherProtocol;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ServerProcessCommandTest {
    @Test
    void keepsArgumentsWithSpacesAndDropsPortsTheParentHolds() {
        List<String> command = ServerProcessCommand.build("/opt/java/bin/java",
            List.of("-Xmx2g", "-Dmodl.note=with spaces", "-agentlib:jdwp=transport=dt_socket,server=y,address=5005",
                "-Xrunjdwp:transport=dt_socket", "-Dcom.sun.management.jmxremote.port=9010",
                "-Dcom.sun.management.jmxremote.rmi.port=9011", "-Dcom.sun.management.jmxremote.ssl=false"),
            Path.of("/srv/modl/data/updates/versions/3.0.1/modl-server-3.0.1.jar"), new String[] {"--modl.data-dir=/srv/my data"});

        assertThat(command).containsExactly("/opt/java/bin/java", "-XX:+ExitOnOutOfMemoryError", "-Xmx2g", "-Dmodl.note=with spaces",
            "-Dcom.sun.management.jmxremote.ssl=false", "-jar",
            Path.of("/srv/modl/data/updates/versions/3.0.1/modl-server-3.0.1.jar").toAbsolutePath().toString(),
            "--modl.data-dir=/srv/my data");
    }

    @Test
    void theChildDoesNotTakeTheOptionVariablesAgainBecauseItsArgumentsCarryThem() {
        Map<String, String> environment = new HashMap<>(Map.of("JAVA_TOOL_OPTIONS", "-agentlib:jdwp=address=5005",
            "JDK_JAVA_OPTIONS", "-Dfrom.jdk=1", "_JAVA_OPTIONS", "-Xmx1g", "MODL_SERVER_JAVA_OPTIONS", " ", "PATH", "/usr/bin"));

        ServerProcessCommand.prepareEnvironment(environment, "version=3.0.0");

        assertThat(environment).containsOnly(Map.entry("PATH", "/usr/bin"),
            Map.entry(LauncherProtocol.ENVIRONMENT, "version=3.0.0"));
    }

    @Test
    void optionsMeantForTheServerOnlyReachItsJavaLauncherUnchanged() {
        String options = "-agentlib:jdwp=transport=dt_socket,server=y,address=5005 '-Dnote=with spaces'";
        Map<String, String> environment = new HashMap<>(Map.of("JDK_JAVA_OPTIONS", "-Dfrom.supervisor=1",
            "MODL_SERVER_JAVA_OPTIONS", options));

        ServerProcessCommand.prepareEnvironment(environment, "version=3.0.0");

        assertThat(environment).containsOnly(Map.entry("JDK_JAVA_OPTIONS", options),
            Map.entry(LauncherProtocol.ENVIRONMENT, "version=3.0.0"));
    }

    @Test
    void fallsBackToTheRunningJavaHome() {
        assertThat(ServerProcessCommand.javaFromHome()).startsWith(System.getProperty("java.home"));
        assertThat(ServerProcessCommand.javaCommand()).isNotBlank();
    }
}
