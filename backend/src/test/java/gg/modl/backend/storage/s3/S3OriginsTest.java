package gg.modl.backend.storage.s3;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.storage.StorageProperties;
import org.junit.jupiter.api.Test;

class S3OriginsTest {
    @Test
    void aMixedCaseHostAndAnUppercaseSchemeGiveTheLowercaseOrigin() {
        assertThat(S3Origins.originOf("HTTP://MinIO.Lan:9000/bucket")).contains("http://minio.lan:9000");
    }

    @Test
    void theDefaultPortIsLeftOut() {
        assertThat(S3Origins.originOf("https://CDN.example.com:443/media")).contains("https://cdn.example.com");
    }

    @Test
    void addressesThatAreNotWebOriginsGiveNone() {
        assertThat(S3Origins.originOf("ftp://example.com/media")).isEmpty();
        assertThat(S3Origins.originOf("not a url")).isEmpty();
    }

    @Test
    void theOriginsOfACustomEndpointAndPublicUrlAreNormalized() {
        StorageProperties.S3 s3 = new StorageProperties.S3("http://MinIO.Lan:9000", "eu", "bucket", "key", "secret",
            "HTTP://Media.Example.com/files");

        assertThat(S3Origins.of(s3)).containsExactly("http://media.example.com", "http://minio.lan:9000");
    }
}
