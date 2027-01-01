package gg.modl.backend.update.launcher;

import gg.modl.backend.update.deployment.LauncherProtocol;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ServerProcessCommand {
    private static final List<String> DROPPED_PREFIXES = List.of("-agentlib:jdwp", "-Xrunjdwp",
        "-Dcom.sun.management.jmxremote.port=", "-Dcom.sun.management.jmxremote.rmi.port=");
    static final String EXIT_ON_OUT_OF_MEMORY = "-XX:+ExitOnOutOfMemoryError";
    static final String SERVER_OPTIONS = "MODL_SERVER_JAVA_OPTIONS";
    private static final String JAVA_LAUNCHER_OPTIONS = "JDK_JAVA_OPTIONS";
    static final List<String> OPTION_VARIABLES = List.of("JAVA_TOOL_OPTIONS", JAVA_LAUNCHER_OPTIONS, "_JAVA_OPTIONS");

    private ServerProcessCommand() {
    }

    public static List<String> forCurrentJvm(Path jar, String[] programArguments) {
        return build(javaCommand(), ManagementFactory.getRuntimeMXBean().getInputArguments(), jar, programArguments);
    }

    static void prepareEnvironment(Map<String, String> environment, String launcherDescriptor) {
        OPTION_VARIABLES.forEach(environment::remove);
        String serverOptions = environment.remove(SERVER_OPTIONS);
        if (serverOptions != null && !serverOptions.isBlank()) {
            environment.put(JAVA_LAUNCHER_OPTIONS, serverOptions);
        }
        environment.put(LauncherProtocol.ENVIRONMENT, launcherDescriptor);
    }

    static List<String> build(String java, List<String> jvmArguments, Path jar, String[] programArguments) {
        List<String> command = new ArrayList<>();
        command.add(java);
        command.add(EXIT_ON_OUT_OF_MEMORY);
        jvmArguments.stream().filter(ServerProcessCommand::kept).forEach(command::add);
        command.add("-jar");
        command.add(jar.toAbsolutePath().toString());
        command.addAll(Arrays.asList(programArguments));
        return List.copyOf(command);
    }

    static boolean kept(String argument) {
        return DROPPED_PREFIXES.stream().noneMatch(argument::startsWith);
    }

    static String javaCommand() {
        return ProcessHandle.current().info().command().orElseGet(ServerProcessCommand::javaFromHome);
    }

    static String javaFromHome() {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("windows");
        return Path.of(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java").toString();
    }
}
