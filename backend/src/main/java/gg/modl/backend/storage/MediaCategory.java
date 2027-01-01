package gg.modl.backend.storage;

import gg.modl.replay.format.ReplayLimits;
import gg.modl.voice.format.VoiceLimits;
import java.util.Arrays;
import java.util.EnumSet;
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
    REPLAY("replay", "replays", "replays", EnumSet.of(UploadFormat.REPLAY), OptionalLong.of(ReplayLimits.MAX_COMPRESSED_BYTES)),
    VOICE("voice", "voice-clips", "voice", EnumSet.of(UploadFormat.VOICE_CLIP), OptionalLong.of(VoiceLimits.MAX_COMPRESSED_BYTES));

    private static final String TICKET_ENTITY_FOLDER = "tickets";

    private final String uploadType;
    private final String configKey;
    private final String writeFolder;
    private final Set<UploadFormat> formats;
    private final OptionalLong intrinsicLimitBytes;

    MediaCategory(String uploadType, String configKey, String writeFolder, Set<UploadFormat> formats, OptionalLong intrinsicLimitBytes) {
        this.uploadType = uploadType;
        this.configKey = configKey;
        this.writeFolder = writeFolder;
        this.formats = formats;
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

    public boolean allows(UploadFormat format) {
        return formats.contains(format);
    }

    public boolean allowsContentType(String contentType) {
        return formats.stream().map(UploadFormat::contentType).anyMatch(contentType::equals);
    }

    public boolean staffOnly() {
        return this == REPLAY || this == VOICE;
    }

    public boolean attachedOnSubmission() {
        return this == EVIDENCE || this == TICKET || this == APPEAL || this == ARTICLE;
    }

    public List<UploadFormat> formats() {
        return formats.stream().sorted().toList();
    }

    long limitBytes(long configuredMaxUploadBytes) {
        return intrinsicLimitBytes.isPresent()
            ? Math.min(intrinsicLimitBytes.getAsLong(), configuredMaxUploadBytes)
            : configuredMaxUploadBytes;
    }

    private static final class Formats {
        private static final long MEGABYTE = 1024L * 1024;
        private static final Set<UploadFormat> IMAGES = EnumSet.of(
            UploadFormat.PNG, UploadFormat.JPEG, UploadFormat.GIF, UploadFormat.APNG, UploadFormat.WEBP);
        private static final Set<UploadFormat> ATTACHMENTS = EnumSet.range(UploadFormat.PNG, UploadFormat.ZIP);
        private static final Set<UploadFormat> ARTICLE_MEDIA = EnumSet.of(
            UploadFormat.PNG, UploadFormat.JPEG, UploadFormat.GIF, UploadFormat.APNG, UploadFormat.WEBP,
            UploadFormat.TEXT, UploadFormat.MARKDOWN);
    }
}
