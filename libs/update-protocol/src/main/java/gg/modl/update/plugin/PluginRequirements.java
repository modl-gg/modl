package gg.modl.update.plugin;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

public final class PluginRequirements {
    public static final String ENTRY = "modl-update/requirements.txt";
    public static final String HEADER = "modl-plugin-requirements 1";
    public static final int MAX_BYTES = 16 * 1024;
    public static final String JAVA = "java";
    public static final String PACKET_EVENTS = "packetevents";

    private static final String NEEDS = "needs";
    private static final String BREAKS = "breaks";
    private static final Pattern SPACE = Pattern.compile(" ");

    private final List<Rule> rules;
    private final boolean understood;

    private PluginRequirements(List<Rule> rules, boolean understood) {
        this.rules = rules;
        this.understood = understood;
    }

    public static PluginRequirements parse(String text) {
        List<Rule> rules = new ArrayList<Rule>();
        String[] lines = text.split("\r?\n");
        boolean understood = lines.length > 1 && lines[0].equals(HEADER);
        for (int i = 1; understood && i < lines.length; i++) {
            if (lines[i].isEmpty()) {
                continue;
            }
            Rule rule = rule(SPACE.split(lines[i], -1));
            if (rule == null) {
                understood = false;
            } else {
                rules.add(rule);
            }
        }
        return new PluginRequirements(rules, understood);
    }

    private static @Nullable Rule rule(String[] parts) {
        if (parts.length == 4 && parts[0].equals(NEEDS)) {
            return new Rule(parts[1], parts[2], parts[3], null);
        }
        if (parts.length == 5 && parts[0].equals(BREAKS)) {
            return new Rule(parts[1], parts[2], parts[3], parts[4]);
        }
        return null;
    }

    public Check check(String server, Map<String, @Nullable String> installed) {
        if (!understood) {
            return Check.UNKNOWN;
        }
        boolean supported = false;
        for (Rule rule : rules) {
            if (!rule.server.equals(server)) {
                continue;
            }
            supported = true;
            String version = installed.get(rule.name);
            if (!installed.containsKey(rule.name)) {
                return Check.UNKNOWN;
            }
            UnmetRequirement unmet = rule.unmetBy(version);
            if (unmet != null) {
                return new Check(Verdict.UNMET, unmet);
            }
        }
        return supported ? Check.MET : Check.UNSUPPORTED;
    }

    public enum Verdict {
        MET,
        UNMET,
        UNKNOWN,
        UNSUPPORTED
    }

    public static final class Check {
        private static final Check MET = new Check(Verdict.MET, null);
        private static final Check UNKNOWN = new Check(Verdict.UNKNOWN, null);
        private static final Check UNSUPPORTED = new Check(Verdict.UNSUPPORTED, null);

        private final Verdict verdict;
        private final @Nullable UnmetRequirement requirement;

        private Check(Verdict verdict, @Nullable UnmetRequirement requirement) {
            this.verdict = verdict;
            this.requirement = requirement;
        }

        public Verdict verdict() {
            return verdict;
        }

        public Optional<UnmetRequirement> requirement() {
            return Optional.ofNullable(requirement);
        }
    }

    private static final class Rule {
        private final String server;
        private final String name;
        private final String from;
        private final @Nullable String brokenTo;

        private Rule(String server, String name, String from, @Nullable String brokenTo) {
            this.server = server;
            this.name = name;
            this.from = from;
            this.brokenTo = brokenTo;
        }

        @Nullable UnmetRequirement unmetBy(@Nullable String installed) {
            if (brokenTo == null) {
                boolean met = installed != null && NumericVersion.compare(installed, from) >= 0;
                return met ? null : new UnmetRequirement(name, from, installed);
            }
            boolean broken = installed != null && NumericVersion.compare(installed, from) >= 0
                && NumericVersion.compare(installed, brokenTo) <= 0;
            return broken ? new UnmetRequirement(name, ">" + brokenTo, installed) : null;
        }
    }
}
