package gg.modl.backend.storage;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public enum UploadFormat {
    PNG("image/png", "png"),
    JPEG("image/jpeg", "jpg", "jpeg", "jfif"),
    GIF("image/gif", "gif"),
    APNG("image/apng", "apng"),
    WEBP("image/webp", "webp"),
    MP4("video/mp4", "mp4"),
    WEBM("video/webm", "webm"),
    QUICKTIME("video/quicktime", "mov"),
    MATROSKA("video/x-matroska", "mkv"),
    MP3("audio/mpeg", "mp3"),
    OGG("audio/ogg", "ogg"),
    WAV("audio/wav", "wav"),
    M4A("audio/mp4", "m4a"),
    PDF("application/pdf", "pdf"),
    TEXT("text/plain", "txt", "log"),
    MARKDOWN("text/markdown", "md"),
    JSON("application/json", "json"),
    YAML("application/yaml", "yml", "yaml"),
    ZIP("application/zip", "zip"),
    REPLAY("application/octet-stream", "modlreplay"),
    VOICE_CLIP("application/zip", "modlvoice");

    private final String contentType;
    private final List<String> endings;

    UploadFormat(String contentType, String... endings) {
        this.contentType = contentType;
        this.endings = List.of(endings);
    }

    public static Optional<UploadFormat> ofFileName(String fileName) {
        String ending = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return fileName.indexOf('.') < 0
            ? Optional.empty()
            : Arrays.stream(values()).filter(format -> format.endings.contains(ending)).findFirst();
    }

    public String contentType() {
        return contentType;
    }

    public List<String> endings() {
        return endings;
    }
}
