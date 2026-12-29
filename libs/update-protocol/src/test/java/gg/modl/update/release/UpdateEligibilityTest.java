package gg.modl.update.release;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.TestReleases;
import gg.modl.update.release.UpdateEligibility.Host;
import gg.modl.update.release.UpdateEligibility.Reason;
import gg.modl.update.version.ReleaseVersion;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UpdateEligibilityTest {
    private static final ReleaseVersion V300 = ReleaseVersion.parse("3.0.0");
    private static final TestReleases SIGNER = TestReleases.create();

    @Test
    void aSameLinePatchIsAvailableToEveryManagedHost() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.0.1"));

        assertTrue(UpdateEligibility.decide(release, embedded(), V300, 21).installable());
        assertTrue(UpdateEligibility.decide(release, jar(), V300, 21).installable());
        assertEquals(Reason.DOCKER_PULL, UpdateEligibility.decide(release, Host.docker(), V300, 21).reason());
        assertEquals(Reason.UNMANAGED, UpdateEligibility.decide(release, Host.unmanaged(), V300, 21).reason());
    }

    @Test
    void aReleaseThatNeedsAnEarlierStepNamesItOnEveryHost() throws Exception {
        ReleaseVersion step = ReleaseVersion.parse("3.0.2");
        SignedRelease release = release(TestReleases.manifest("3.0.4").minUpgradeFrom(step));

        for (Host host : new Host[] {embedded(), jar(), Host.docker(), Host.unmanaged()}) {
            UpdateEligibility eligibility = UpdateEligibility.decide(release, host, V300, 21);
            assertEquals(Reason.UPGRADE_PATH_UNSUPPORTED, eligibility.reason());
            assertEquals(step, eligibility.requiredVersion());
        }
        assertTrue(UpdateEligibility.decide(release, jar(), step, 21).installable());
    }

    @Test
    void theLineIsCheckedBeforeTheHostFloor() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.1.0").minHostVersion(ReleaseVersion.parse("3.1.0")));

        UpdateEligibility eligibility = UpdateEligibility.decide(release, embedded(), V300, 21);

        assertEquals(Reason.PLUGIN_JAR_REQUIRED, eligibility.reason());
        assertEquals(ReleaseVersion.parse("3.1.0"), eligibility.requiredVersion());
    }

    @Test
    void hostFloorsNameTheVersionTheyNeed() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.0.2")
            .minHostVersion(ReleaseVersion.parse("3.0.1"))
            .minLauncherVersion(ReleaseVersion.parse("3.0.1")));

        UpdateEligibility embedded = UpdateEligibility.decide(release, embedded(), V300, 21);
        UpdateEligibility jar = UpdateEligibility.decide(release, jar(), V300, 21);

        assertEquals(Reason.HOST_TOO_OLD, embedded.reason());
        assertEquals(ReleaseVersion.parse("3.0.1"), embedded.requiredVersion());
        assertEquals(Reason.LAUNCHER_TOO_OLD, jar.reason());
        assertEquals(ReleaseVersion.parse("3.0.1"), jar.requiredVersion());
    }

    @Test
    void javaIsCheckedAfterTheHost() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.0.1").minJava(25));

        UpdateEligibility eligibility = UpdateEligibility.decide(release, jar(), V300, 21);

        assertEquals(Reason.JAVA_TOO_OLD, eligibility.reason());
        assertEquals(25, eligibility.requiredJava());
    }

    @Test
    void aHostThatDoesNotTrustTheSignerIsRefused() throws Exception {
        SignedRelease release = release(TestReleases.manifest("3.0.1"));

        assertEquals(Reason.SIGNING_KEY_UNKNOWN_TO_HOST,
            UpdateEligibility.decide(release, Host.jarLauncher(V300, Set.of("0123456789abcdef")), V300, 21).reason());
    }

    @Test
    void anUnknownRequirementIsRefused() throws Exception {
        Map<String, Object> manifest = new LinkedHashMap<>(TestReleases.readJson(TestReleases.manifest("3.0.1").write()));
        manifest.put("requires", Map.of("glibc", "2.40"));
        SignedRelease release = SignedRelease.verify(SIGNER.envelope(TestReleases.writeJson(manifest)), SIGNER.keys());

        assertEquals(Reason.REQUIREMENT_UNKNOWN, UpdateEligibility.decide(release, jar(), V300, 21).reason());
    }

    private static SignedRelease release(ReleaseManifestWriter manifest) throws ReleaseVerificationException {
        return SignedRelease.verify(SIGNER.envelope(manifest), SIGNER.keys());
    }

    private static Host embedded() {
        return Host.embeddedPlugin(V300, Set.of(SIGNER.keyId()));
    }

    private static Host jar() {
        return Host.jarLauncher(V300, Set.of(SIGNER.keyId()));
    }
}
