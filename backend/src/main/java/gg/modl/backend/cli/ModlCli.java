package gg.modl.backend.cli;

import gg.modl.backend.infrastructure.util.FailureDescriptions;
import java.io.PrintStream;
import java.time.Clock;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class ModlCli {
    private static final int SUCCESS = 0;
    private static final int FAILURE = 1;
    private static final int USAGE_ERROR = 2;
    private static final String LAUNCHER = "java -jar modl-server.jar ";
    private static final String SERVER_OPTION_PREFIX = "--";
    private static final String HELP_COMMAND = "help";
    private static final Set<String> HELP_OPTIONS = Set.of("--help", "-h");
    private static final List<CliCommand> COMMANDS = List.of(
        new BackupCommand(),
        new RestoreCommand(),
        new CopyDatabaseCommand(),
        new UpdateCommand()
    );

    private ModlCli() {
    }

    public static boolean handles(String[] args) {
        return args.length > 0 && (!args[0].startsWith(SERVER_OPTION_PREFIX) || asksForHelp(args));
    }

    public static int run(String[] args, Map<String, Object> dotenv) {
        return run(args, dotenv, System.out, System.err);
    }

    static int run(String[] args, Map<String, Object> dotenv, PrintStream out, PrintStream err) {
        Optional<CliCommand> resolved = command(args[0]);
        if (asksForHelp(args)) {
            resolved.ifPresentOrElse(command -> printCommandUsage(out, command), () -> printUsage(out));
            return SUCCESS;
        }
        if (resolved.isEmpty()) {
            err.println("Unknown command " + args[0]);
            printUsage(err);
            return USAGE_ERROR;
        }
        CliCommand command = resolved.get();
        CliLogging.quiet();
        try {
            CliArguments arguments = CliArguments.parse(args, command.options(), command.flags());
            command.run(arguments, new CliContext(CliSettings.resolve(dotenv), out, Clock.system(ZoneId.systemDefault())));
            return SUCCESS;
        } catch (CliUsageException e) {
            err.println(e.getMessage());
            printCommandUsage(err, command);
            return USAGE_ERROR;
        } catch (Exception e) {
            err.println("modl " + command.name() + " failed: " + FailureDescriptions.describe(e));
            return FAILURE;
        }
    }

    private static boolean asksForHelp(String[] args) {
        return HELP_COMMAND.equals(args[0]) || Arrays.stream(args).anyMatch(HELP_OPTIONS::contains);
    }

    private static void printUsage(PrintStream stream) {
        stream.println("Usage:");
        stream.println("  " + LAUNCHER.trim() + "                 start the modl server");
        for (CliCommand command : COMMANDS) {
            stream.println("  " + LAUNCHER + command.usage());
        }
    }

    private static void printCommandUsage(PrintStream stream, CliCommand command) {
        stream.println("Usage: " + LAUNCHER + command.usage());
    }

    private static Optional<CliCommand> command(String name) {
        return COMMANDS.stream().filter(command -> command.name().equals(name)).findFirst();
    }
}
