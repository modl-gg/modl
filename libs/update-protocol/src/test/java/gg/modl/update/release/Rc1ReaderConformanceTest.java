package gg.modl.update.release;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gg.modl.update.TestReleases;
import gg.modl.update.version.ReleaseVersion;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class Rc1ReaderConformanceTest {
    private static final String RC1_JAR = "/gg/modl/update/rc1/update-protocol-3.0.0-rc.1.jar";
    private static final String RC1_JAR_SHA256 = "2264f948f5ed0da7593112ab1a9581a40238a6ae07e9ed741decc7f269693199";
    private static final String RC1_ENVELOPE = "/gg/modl/update/rc1/modl-release-3.0.0-rc.1.json";

    @TempDir
    static Path directory;
    private static URLClassLoader rc1;

    @BeforeAll
    static void loadTheReleasedReader() throws IOException {
        byte[] jar = resource(RC1_JAR);
        assertEquals(RC1_JAR_SHA256, TestReleases.sha256(jar));
        Path copy = directory.resolve("update-protocol-3.0.0-rc.1.jar");
        Files.write(copy, jar);
        rc1 = new URLClassLoader(new URL[] {copy.toUri().toURL()}, ClassLoader.getPlatformClassLoader());
    }

    @AfterAll
    static void closeTheReleasedReader() throws IOException {
        rc1.close();
    }

    @Test
    void rc1ReadsAStableReleaseFromTheWriter() throws Exception {
        assertRc1Reads("3.0.1");
    }

    @Test
    void rc1ReadsAPrereleaseFromTheWriter() throws Exception {
        assertRc1Reads("3.0.0-rc.2");
    }

    @Test
    void rc1ReadsAReleaseThatUsesEveryOptionalField() throws Exception {
        TestReleases signer = TestReleases.create();
        byte[] envelope = signer.envelope(TestReleases.manifest("3.0.2")
            .critical(true)
            .minHostVersion(ReleaseVersion.parse("3.0.1"))
            .minLauncherVersion(ReleaseVersion.parse("3.0.1"))
            .revokeKey("0123456789abcdef"));

        Object manifest = rc1Manifest(envelope, signer);

        assertEquals(ReleaseVersion.parse("3.0.2").toString(), call(manifest, "version").toString());
        assertEquals(true, call(manifest, "critical"));
    }

    @Test
    void rc1VerifiesTheFirstOfSeveralSignatures() throws Exception {
        TestReleases first = TestReleases.create();
        TestReleases second = TestReleases.create();
        byte[] envelope = TestReleases.envelopeSignedBy(TestReleases.manifest("3.0.1").write(), List.of(first, second));

        assertEquals("3.0.1", call(rc1Manifest(envelope, first), "version").toString());
    }

    @Test
    void rc1AndTheNewReaderReadARecoveryRelease() throws Exception {
        TestReleases signing = TestReleases.create();
        TestReleases recovery = TestReleases.create();
        String stolen = TestReleases.create().keyId();
        byte[] payload = TestReleases.manifest("3.0.1").revokeKey(stolen).write();
        Map<String, Object> envelope = TestReleases.readJson(TestReleases.envelopeSignedBy(payload, List.of(signing, recovery)));
        envelope.put("keyId", recovery.keyId());
        envelope.put("signature", Base64.getEncoder().encodeToString(recovery.sign(payload)));
        byte[] recoveryRelease = TestReleases.writeJson(envelope);

        assertEquals("3.0.1", call(rc1Manifest(recoveryRelease, recovery), "version").toString());
        SignedRelease release = SignedRelease.verify(recoveryRelease, TestReleases.keys(signing, recovery));
        assertEquals(Set.of(signing.keyId(), recovery.keyId()), release.verifiedKeyIds());
        assertEquals(Set.of(stolen), release.honoredRevocations().keys());
    }

    @Test
    void rc1HostsRefuseToInstallFromTheNewWriter() throws Exception {
        TestReleases signer = TestReleases.create();
        Object manifest = rc1Manifest(signer.envelope(TestReleases.manifest("3.0.1")), signer);
        Class<?> contract = rc1.loadClass("gg.modl.update.EmbeddedUpdateContract");

        assertEquals(Rc1ReaderFields.LAUNCHER_API, call(manifest, "launcherApi"));
        assertEquals(Rc1ReaderFields.EMBEDDED_HOST_API, call(manifest, "embeddedHostApi"));
        assertNotEquals(contract.getField("LAUNCHER_API").get(null), call(manifest, "launcherApi"));
        assertNotEquals(contract.getField("HOST_API").get(null), call(manifest, "embeddedHostApi"));
    }

    @Test
    void theNewReaderVerifiesThePublishedRc1Release() throws Exception {
        SignedRelease release = SignedRelease.verify(resource(RC1_ENVELOPE), ReleaseKeys.bundled());

        assertEquals(ReleaseVersion.parse("3.0.0-rc.1"), release.version());
        assertEquals("modl-server-3.0.0-rc.1.jar", release.manifest().artifact(ArtifactKind.SERVER).orElseThrow().file());
        assertEquals(Set.of("94731ab187c48467"), release.verifiedKeyIds());
    }

    private static void assertRc1Reads(String version) throws Exception {
        TestReleases signer = TestReleases.create();
        Object manifest = rc1Manifest(signer.envelope(TestReleases.manifest(version)), signer);

        assertEquals(version, call(manifest, "version").toString());
        Class<?> kinds = rc1.loadClass("gg.modl.update.ArtifactKind");
        for (Object rc1Kind : kinds.getEnumConstants()) {
            ArtifactKind kind = ArtifactKind.valueOf(((Enum<?>) rc1Kind).name());
            Object artifact = rc1.loadClass("gg.modl.update.ReleaseManifest").getMethod("artifact", kinds).invoke(manifest, rc1Kind);
            assertEquals(kind.fileName(ReleaseVersion.parse(version)), call(artifact, "file"));
        }
        assertTrue(TestReleases.readJson(TestReleases.manifest(version).write()).get("artifacts").toString().contains("fabric"));
    }

    private static Object rc1Manifest(byte[] envelope, TestReleases signer) throws Exception {
        Class<?> keysType = rc1.loadClass("gg.modl.update.ReleaseKeys");
        Class<?> jsonType = rc1.loadClass("gg.modl.update.JsonMaps");
        Object keys = keysType.getMethod("parse", String.class).invoke(null, signer.publicKeyBase64());
        Object json = Proxy.newProxyInstance(rc1, new Class<?>[] {jsonType}, (proxy, method, arguments) -> {
            if ("read".equals(method.getName())) {
                return TestReleases.readJson((byte[]) arguments[0]);
            }
            if ("write".equals(method.getName())) {
                return TestReleases.writeJson(castMap(arguments[0]));
            }
            return method.invoke(proxy, arguments);
        });
        Method verify = rc1.loadClass("gg.modl.update.SignedRelease").getMethod("verify", byte[].class, keysType, jsonType);
        try {
            return call(verify.invoke(null, envelope, keys, json), "manifest");
        } catch (InvocationTargetException e) {
            throw new AssertionError("modl 3.0.0-rc.1 refuses the release file: " + e.getCause().getMessage(), e.getCause());
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }

    private static Object call(Object target, String method) throws Exception {
        Method accessor = target.getClass().getMethod(method);
        accessor.setAccessible(true);
        return accessor.invoke(target);
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream in = Rc1ReaderConformanceTest.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("Missing test resource " + name);
            }
            return in.readAllBytes();
        }
    }
}
