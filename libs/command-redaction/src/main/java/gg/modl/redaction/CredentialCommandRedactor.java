package gg.modl.redaction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class CredentialCommandRedactor {
    private static final String REDACTED = " [REDACTED]";
    private static final Pattern WORD = Pattern.compile("[^\\s\\p{Z}]++", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern SECRET_ASSIGNMENT =
            Pattern.compile("(?:--)?(?:password|pass|token|secret)=", Pattern.CASE_INSENSITIVE);
    private static final String SECRET_FLAG = "--password";

    private static final List<String> BUILT_IN_COMMAND_PATHS = Collections.unmodifiableList(Arrays.asList(
            "l", "log", "login", "logar", "autologin", "forcelogin", "startsession",
            "reg", "register", "registrar", "forceregister", "forcereg",
            "unreg", "unregister", "forceunregister", "rmpass",
            "cp", "cpw", "changepassword", "changepass", "changepw", "changepwd", "passch", "passwd", "password",
            "setpassword", "setpass", "createpassword", "forcecreatepassword",
            "forcechangepassword", "forcechangepass", "fcp", "trocarsenha", "mudarsenha",
            "resetpassword", "recovery", "requestpasswordrecovery", "confirmpasswordrecovery", "confirmpasswordreset",
            "email", "setemail", "addemail", "bindemail", "verification", "verifyemail",
            "2fa", "totp", "2fauth", "2fauthcode", "2faconfirm", "activatesecondfactor", "deactivatesecondfactor",
            "auth", "authme", "nlogin", "openlogin", "librelogin", "catseedlogin", "cslogin", "xauth", "lac",
            "premium", "license",
            "account changepassword", "account unregister",
            "modl link", "tclaim", "claimticket",
            "authenticate", "pass", "setpw", "resetpw", "resetpass", "recover", "forgotpassword", "addpassword",
            "pin", "otp", "mfa", "2pa", "senha", "contrasena", "wachtwoord", "motdepasse"));
    private static final List<String> CREDENTIAL_NAME_PARTS = Collections.unmodifiableList(Arrays.asList(
            "password", "passwd", "login", "register", "totp", "2fa"));
    private static final CredentialCommandRedactor BUILT_IN =
            new CredentialCommandRedactor(Collections.<String>emptyList(), label -> Collections.<String>emptySet());

    private final Set<String> commandPaths;
    private final int pathSearchWords;
    private final Function<String, ? extends Collection<String>> rootNames;

    public CredentialCommandRedactor(Collection<String> additionalCommandPaths,
                                     Function<String, ? extends Collection<String>> rootNames) {
        this.rootNames = rootNames;
        List<String> commands = new ArrayList<>(BUILT_IN_COMMAND_PATHS);
        commands.addAll(additionalCommandPaths);
        Set<String> paths = new HashSet<>();
        int longest = 0;
        for (String command : commands) {
            List<String> names = commandNamesOf(command);
            if (names.isEmpty()) continue;
            paths.add(String.join(" ", names));
            longest = Math.max(longest, names.size());
        }
        this.commandPaths = Collections.unmodifiableSet(paths);
        this.pathSearchWords = longest;
    }

    public static CredentialCommandRedactor builtIn() {
        return BUILT_IN;
    }

    public String redact(String commandLine) {
        int commandStart = 0;
        while (true) {
            Scan scan = scanResolvingAliases(commandLine, commandStart);
            if (scan.secretStart >= 0) return redactedAfter(commandLine, scan.secretStart);
            if (scan.wrappedCommandStart < 0) return commandLine;
            commandStart = scan.wrappedCommandStart;
        }
    }

    private Scan scanResolvingAliases(String commandLine, int commandStart) {
        Scan typed = scan(commandLine, commandStart, null);
        if (typed.found()) return typed;
        String label = rootLabel(commandLine, commandStart);
        if (label.isEmpty()) return Scan.NOTHING;
        for (String name : rootNames.apply(label)) {
            String root = name == null ? "" : commandName(name);
            if (root.isEmpty()) continue;
            Scan resolved = scan(commandLine, commandStart, root);
            if (resolved.found()) return resolved;
        }
        return Scan.NOTHING;
    }

    private Scan scan(String commandLine, int commandStart, @Nullable String resolvedRoot) {
        Matcher words = wordsFrom(commandLine, commandStart);
        StringBuilder path = new StringBuilder();
        CommandWrapper wrapper = null;
        String previousWord = "";
        int position = 0;
        while (words.find()) {
            String word = words.group();
            String name = position < pathSearchWords ? commandName(word) : "";
            if (position == 0 && name.isEmpty()) continue;
            if (position == 0 && resolvedRoot != null) name = resolvedRoot;
            if (wrapper != null && wrapper.wrappedCommandStartsAt(position, previousWord)) {
                return Scan.wrappedCommandAt(words.start());
            }
            if (position < pathSearchWords) {
                if (position > 0) path.append(' ');
                path.append(name);
            }
            if (takesCredentials(position, path.toString(), name) || SECRET_FLAG.equalsIgnoreCase(word)) {
                return Scan.secretAt(words.end());
            }
            Matcher assignment = SECRET_ASSIGNMENT.matcher(word);
            if (assignment.lookingAt()) return Scan.secretAt(words.start() + assignment.end());
            if (position == 0) wrapper = CommandWrapper.named(name);
            previousWord = word;
            position++;
        }
        return Scan.NOTHING;
    }

    private static String rootLabel(String commandLine, int commandStart) {
        Matcher words = wordsFrom(commandLine, commandStart);
        while (words.find()) {
            if (!commandName(words.group()).isEmpty()) return withoutSlashes(words.group()).toLowerCase(Locale.ROOT);
        }
        return "";
    }

    private static Matcher wordsFrom(String commandLine, int commandStart) {
        Matcher words = WORD.matcher(commandLine);
        words.region(commandStart, commandLine.length());
        return words;
    }

    private boolean takesCredentials(int position, String path, String name) {
        if (position >= pathSearchWords) return false;
        return commandPaths.contains(path) || (position == 0 && hasCredentialNamePart(name));
    }

    private static boolean hasCredentialNamePart(String name) {
        for (String part : CREDENTIAL_NAME_PARTS) {
            if (name.contains(part)) return true;
        }
        return false;
    }

    private static String redactedAfter(String commandLine, int secretStart) {
        boolean hasSecret = WORD.matcher(commandLine).find(secretStart);
        return hasSecret ? commandLine.substring(0, secretStart) + REDACTED : commandLine;
    }

    private static List<String> commandNamesOf(String command) {
        Matcher words = WORD.matcher(command);
        List<String> names = new ArrayList<>();
        while (words.find()) {
            String name = commandName(words.group());
            if (names.isEmpty() && name.isEmpty()) continue;
            names.add(name);
        }
        return names;
    }

    private static String commandName(String word) {
        String invoked = withoutSlashes(word);
        return invoked.substring(invoked.lastIndexOf(':') + 1).toLowerCase(Locale.ROOT);
    }

    private static String withoutSlashes(String word) {
        int start = 0;
        while (start < word.length() && word.charAt(start) == '/') {
            start++;
        }
        return word.substring(start);
    }

    private static final class Scan {
        static final Scan NOTHING = new Scan(-1, -1);

        final int secretStart;
        final int wrappedCommandStart;

        private Scan(int secretStart, int wrappedCommandStart) {
            this.secretStart = secretStart;
            this.wrappedCommandStart = wrappedCommandStart;
        }

        static Scan secretAt(int secretStart) {
            return new Scan(secretStart, -1);
        }

        static Scan wrappedCommandAt(int wrappedCommandStart) {
            return new Scan(-1, wrappedCommandStart);
        }

        boolean found() {
            return secretStart >= 0 || wrappedCommandStart >= 0;
        }
    }
}
