package gg.modl.backend.update.install;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.update.UpdateProperties;
import gg.modl.backend.update.check.ReleaseHttpClient;
import gg.modl.update.TestReleases;
import gg.modl.update.release.ArtifactKind;
import gg.modl.update.release.ReleaseArtifact;
import gg.modl.update.release.SignedRelease;
import gg.modl.update.state.UpdateFiles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArtifactDownloaderTest {
    private static final byte[] JAR = "server jar".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path data;

    @Test
    void aVerifiedFileIsUsedAgainAndADamagedOneIsDownloadedAgain() throws Exception {
        ReleaseHttpClient http = mock(ReleaseHttpClient.class);
        when(http.download(any(), any(), anyLong(), any(), any())).thenAnswer(call -> {
            Files.write(call.getArgument(1), JAR);
            return TestReleases.sha256(JAR);
        });
        TestReleases signer = TestReleases.create();
        SignedRelease release = SignedRelease.verify(signer.envelope(TestReleases.manifest("3.1.0", Map.of(ArtifactKind.SERVER, JAR))),
            signer.keys());
        ReleaseArtifact artifact = release.manifest().artifact(ArtifactKind.SERVER).orElseThrow();
        ArtifactDownloader downloader = new ArtifactDownloader(http,
            new UpdateProperties(null, null, null, "https://releases.invalid", null));
        UpdateFiles files = new UpdateFiles(data);

        Path first = downloader.download(files, release, artifact, percent -> {
        });
        downloader.download(files, release, artifact, percent -> {
        });
        verify(http, times(1)).download(any(), any(), anyLong(), any(), any());

        Files.writeString(first, "damaged");
        downloader.download(files, release, artifact, percent -> {
        });
        verify(http, times(2)).download(any(), any(), anyLong(), any(), any());
        assertThat(first).hasBinaryContent(JAR);
    }
}
