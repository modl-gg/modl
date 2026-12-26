package gg.modl.backend.media.controller;

import gg.modl.backend.media.StoredMediaFile;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

public final class MediaFileResponses {
    private static final String NO_SNIFF = "nosniff";

    private MediaFileResponses() {
    }

    public static ResponseEntity<InputStreamResource> serve(StoredMediaFile file, String fileName) {
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .contentLength(file.size())
            .cacheControl(CacheControl.noStore().cachePrivate())
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
            .header("X-Content-Type-Options", NO_SNIFF)
            .body(new InputStreamResource(file::open));
    }
}
