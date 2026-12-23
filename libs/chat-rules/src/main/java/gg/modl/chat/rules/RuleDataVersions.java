package gg.modl.chat.rules;

import gg.modl.chat.text.BundledResource;
import gg.modl.chat.text.CharacterClasses;

import java.nio.charset.StandardCharsets;

public final class RuleDataVersions {
    public static final int VERSION = 1;
    public static final String BEHAVIOR_RECORD = "engine-behavior.txt";

    private RuleDataVersions() {
    }

    public static String dataVersions() {
        return "unicode " + CharacterClasses.unicodeVersion() + ' ' + CharacterClasses.tablesSha256() + '\n'
                + "domains " + TopLevelDomains.INSTANCE.version() + ' ' + TopLevelDomains.INSTANCE.sha256() + '\n';
    }

    public static String behaviorRecord() {
        return PinnedBehavior.RECORD;
    }

    public static String record(String behaviorDigest) {
        return "engine " + VERSION + ' ' + behaviorDigest;
    }

    private static final class PinnedBehavior {
        static final String RECORD = new String(BundledResource.bytes(RuleDataVersions.class, BEHAVIOR_RECORD), StandardCharsets.UTF_8).trim();
    }
}
