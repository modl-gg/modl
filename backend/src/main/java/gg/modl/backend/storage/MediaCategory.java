package gg.modl.backend.storage;

import gg.modl.minecraft.replay.format.ReplayLimits;
import gg.modl.voice.format.VoiceLimits;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.stream.Stream;

public enum MediaCategory {
    EVIDENCE("evidence", "evidence", "evidence", Formats.ATTACHMENTS, OptionalLong.empty()),
    TICKET("ticket", "tickets", "ticket", Formats.ATTACHMENTS, OptionalLong.empty()),
    APPEAL("appeal", "appeals", "appeal", Formats.ATTACHMENTS, OptionalLong.empty()),
    ARTICLE("article", "articles", "article", Formats.ARTICLE_MEDIA, OptionalLong.of(50L * Formats.MEGABYTE)),
    SERVER_ICON("server-icon", "server-icons", "server-icon", Formats.IMAGES, OptionalLong.of(10L * Formats.MEGABYTE)),
    REPLAY("replay", "replays", "replays", Set.of("application/octet-stream"), OptionalLong.of(ReplayLimits.MAX_COMPRESSED_BYTES)),
    VOICE("voice", "voice-clips", "voice", Set.of("application/zip"), OptionalLong.of(VoiceLimits.MAX_COMPRESSED_BYTES));

    private static final String TICKET_ENTITY_FOLDER = "tickets";

    private final String uploadType;
    private final String configKey;
    private final String writeFolder;
    private final Set<String> contentTypes;
    private final OptionalLong intrinsicLimitBytes;

    MediaCategory(String uploadType, String configKey, String writeFolder, Set<String> contentTypes, OptionalLong intrinsicLimitBytes) {
        this.uploadType = uploadType;
        this.configKey = configKey;
        this.writeFolder = writeFolder;
        this.contentTypes = contentTypes;
        this.intrinsicLimitBytes = intrinsicLimitBytes;
    }

    public static Optional<MediaCategory> fromUploadType(String uploadType) {
        return Arrays.stream(values())
            .filter(category -> category.uploadType.equals(uploadType))
            .findFirst();
    }

    public static Optional<MediaCategory> fromKeyFolder(String folder) {
        return Arrays.stream(values())
            .filter(category -> category.keyFolders().stream().anyMatch(folder::equalsIgnoreCase))
            .findFirst();
    }

    public String uploadType() {
        return uploadType;
    }

    public String entityFolder() {
        return this == TICKET ? TICKET_ENTITY_FOLDER : uploadType;
    }

    public String writeFolder() {
        return writeFolder;
    }

    public List<String> keyFolders() {
        return Stream.of(uploadType, entityFolder(), configKey, writeFolder).distinct().toList();
    }

    public String configKey() {
        return configKey;
    }

    public boolean allows(String contentType) {
        return contentTypes.contains(contentType);
    }

    public boolean staffOnly() {
        return this == REPLAY || this == VOICE;
    }

    public boolean attachedOnSubmission() {
        return this == EVIDENCE || this == TICKET || this == APPEAL || this == ARTICLE;
    }

    public List<String> contentTypes() {
        return contentTypes.stream().sorted().toList();
    }

    long limitBytes(long configuredMaxUploadBytes) {
        return intrinsicLimitBytes.isPresent()
            ? Math.min(intrinsicLimitBytes.getAsLong(), configuredMaxUploadBytes)
            : configuredMaxUploadBytes;
    }

    private static final class Formats {
        private static final long MEGABYTE = 1024L * 1024;
        private static final Set<String> IMAGES = Set.of("image/png", "image/jpeg", "image/gif", "image/apng", "image/webp");
        private static final Set<String> ATTACHMENTS = Set.of(
            "image/png", "image/jpeg", "image/gif", "image/apng", "image/webp",
            "video/mp4", "video/webm", "video/quicktime", "video/x-matroska",
            "application/pdf", "text/plain", "text/markdown"
        );
        private static final Set<String> ARTICLE_MEDIA = Set.of(
            "image/png", "image/jpeg", "image/gif", "image/webp", "image/apng", "text/plain", "text/markdown"
        );
    }
}
