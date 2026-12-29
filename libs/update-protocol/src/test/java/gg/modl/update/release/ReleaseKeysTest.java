package gg.modl.update.release;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.TestReleases;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ReleaseKeysTest {
    private static final String CI_SIGNING_KEY = "94731ab187c48467";
    private static final String OFFLINE_RECOVERY_KEY = "95f9118f06498bce";

    @Test
    void theBundledKeysAreTheCiSigningKeyAndTheOfflineRecoveryKey() {
        ReleaseKeys bundled = ReleaseKeys.bundled();

        assertEquals(Set.of(CI_SIGNING_KEY, OFFLINE_RECOVERY_KEY), bundled.keyIds());
        assertEquals(ReleaseKeyRole.SIGNING, bundled.role(CI_SIGNING_KEY));
        assertEquals(ReleaseKeyRole.RECOVERY, bundled.role(OFFLINE_RECOVERY_KEY));
    }

    @Test
    void readsEachKeyWithItsRole() {
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        TestReleases spare = TestReleases.create();

        ReleaseKeys keys = ReleaseKeys.parse("# comment\n\n  " + signing.keyLine(ReleaseKeyRole.SIGNING) + "  \r\n"
            + recovery.keyLine(ReleaseKeyRole.RECOVERY) + "\n" + spare.keyLine(ReleaseKeyRole.RECOVERY) + "\n");

        assertEquals(ReleaseKeyRole.SIGNING, keys.role(signing.keyId()));
        assertEquals(ReleaseKeyRole.RECOVERY, keys.role(recovery.keyId()));
        assertEquals(ReleaseKeyRole.RECOVERY, keys.role(spare.keyId()));
        assertNull(keys.role(TestReleases.create().keyId()));
    }

    @Test
    void aFileWithoutKeysOffersNoUpdates() {
        assertTrue(ReleaseKeys.parse("").isEmpty());
        assertTrue(ReleaseKeys.parse("# only a comment\n").isEmpty());
    }

    @Test
    void refusesALineWithoutARole() {
        assertRefused(TestReleases.create().publicKeyBase64(), "Line 1 of the release keys is not \"<role> <base64 public key>\"");
        assertRefused("recovery " + TestReleases.create().publicKeyBase64() + " extra", "is not \"<role> <base64 public key>\"");
    }

    @Test
    void refusesAnUnknownRole() {
        assertRefused("# header\nbackup " + TestReleases.create().publicKeyBase64(),
            "Line 2 of the release keys has the role \"backup\"; the roles are signing and recovery");
        assertRefused("RECOVERY " + TestReleases.create().publicKeyBase64(), "has the role \"RECOVERY\"");
    }

    @Test
    void refusesAKeyThatIsNotBase64() {
        assertRefused("recovery not*base64", "Line 1 of the release keys does not end in a base64 public key");
    }

    @Test
    void refusesTheSameKeyTwice() {
        TestReleases key = TestReleases.create();

        assertRefused(key.keyLine(ReleaseKeyRole.SIGNING) + "\n" + key.keyLine(ReleaseKeyRole.RECOVERY),
            "Line 2 of the release keys lists the key " + key.keyId() + " again");
    }

    @Test
    void refusesKeysWithoutARecoveryKey() {
        assertRefused(TestReleases.create().keyLine(ReleaseKeyRole.SIGNING), "The release keys list no recovery key");
    }

    @Test
    void refusesMoreKeysOfARoleThanAllowed() {
        String recovery = TestReleases.create().keyLine(ReleaseKeyRole.RECOVERY);
        assertRefused(recovery + "\n" + TestReleases.create().keyLine(ReleaseKeyRole.SIGNING) + "\n"
            + TestReleases.create().keyLine(ReleaseKeyRole.SIGNING), "The release keys list 2 signing keys; at most 1 is allowed");
        assertRefused(recovery + "\n" + TestReleases.create().keyLine(ReleaseKeyRole.RECOVERY) + "\n"
            + TestReleases.create().keyLine(ReleaseKeyRole.RECOVERY), "The release keys list 3 recovery keys; at most 2 are allowed");
    }

    private static void assertRefused(String text, String expected) {
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> ReleaseKeys.parse(text));
        assertTrue(failure.getMessage().contains(expected), failure.getMessage());
    }
}
