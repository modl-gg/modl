package gg.modl.backend.storage.service;

import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.StorageFolder;
import gg.modl.backend.storage.StorageKeySegments;
import gg.modl.backend.storage.StorageNamespace;
import org.jspecify.annotations.Nullable;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

public final class StorageKeyUtils {
    private static final Pattern DISALLOWED_CHARACTERS = Pattern.compile("[^a-zA-Z0-9._-]");
    private static final Pattern LEADING_DOTS = Pattern.compile("^\\.+");
    private static final int MAX_SEGMENT_LENGTH = 128;
    private static final String UNCATEGORIZED = "other";

    private StorageKeyUtils() {
    }

    public static String buildKey(MediaCategory category, String fileName, @Nullable String entityId) {
        return buildKey(category.writeFolder(), fileName, entityId);
    }

    public static String buildKey(String uploadType, String fileName, @Nullable String entityId) {
        String safeUploadType = sanitizeSegment(uploadType, "other");
        String safeFileName = sanitizeFileName(fileName);

        if (entityId != null && !entityId.isBlank()) {
            String safeEntityId = sanitizeSegment(TempUploadKeys.canonicalEntityId(entityId), UUID.randomUUID().toString());
            String folder = MediaCategory.fromUploadType(safeUploadType).map(MediaCategory::entityFolder).orElse(safeUploadType);
            String uniqueName = UUID.randomUUID() + "-" + safeFileName;
            return StorageNamespace.KEY_PREFIX + String.join("/", folder, safeEntityId, uniqueName);
        }

        int dotIndex = safeFileName.lastIndexOf('.');
        return uniqueKey(uploadType, dotIndex >= 0 ? safeFileName.substring(dotIndex) : "");
    }

    public static String uniqueKey(String uploadType, String extension) {
        return folderPrefix(uploadType) + UUID.randomUUID() + extension;
    }

    public static String folderPrefix(String uploadType) {
        return StorageNamespace.KEY_PREFIX + sanitizeSegment(uploadType, "other") + "/";
    }

    public static Optional<MediaCategory> categoryOf(String key) {
        return namespaceFolder(key).flatMap(MediaCategory::fromKeyFolder);
    }

    public static boolean inFolder(String key, StorageFolder folder) {
        return namespaceFolder(key).filter(folder.folderName()::equalsIgnoreCase).isPresent();
    }

    public static boolean belongsTo(String key, MediaCategory category) {
        return categoryOf(key).filter(category::equals).isPresent();
    }

    public static String recordedCategory(String key) {
        return categoryOf(key).map(MediaCategory::uploadType).orElse(UNCATEGORIZED);
    }

    public static String parentPrefix(String key) {
        return key.substring(0, key.lastIndexOf('/') + 1);
    }

    public static String siblingKey(String key) {
        String fileName = extractFileName(key);
        int dotIndex = fileName.lastIndexOf('.');
        return parentPrefix(key) + UUID.randomUUID() + (dotIndex >= 0 ? fileName.substring(dotIndex) : "");
    }

    public static String extractFileName(String key) {
        return key.substring(key.lastIndexOf("/") + 1);
    }

    public static String stripLeadingSlash(String key) {
        return key.startsWith("/") ? key.substring(1) : key;
    }

    private static Optional<String> namespaceFolder(String key) {
        if (!key.startsWith(StorageNamespace.KEY_PREFIX)) {
            return Optional.empty();
        }
        int folderEnd = key.indexOf('/', StorageNamespace.KEY_PREFIX.length());
        return folderEnd < 0 ? Optional.empty() : Optional.of(key.substring(StorageNamespace.KEY_PREFIX.length(), folderEnd));
    }

    private static String sanitizeFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "upload.bin";
        }

        String basename = fileName.replace('\\', '/');
        int slashIndex = basename.lastIndexOf('/');
        if (slashIndex >= 0) {
            basename = basename.substring(slashIndex + 1);
        }

        return sanitizeAllowed(basename, "upload.bin");
    }

    private static String sanitizeSegment(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }

        return sanitizeAllowed(value, fallback);
    }

    private static String sanitizeAllowed(String value, String fallback) {
        String sanitized = LEADING_DOTS.matcher(DISALLOWED_CHARACTERS.matcher(value).replaceAll("_")).replaceFirst("");
        if (sanitized.isBlank()) {
            return fallback;
        }
        String bounded = sanitized.length() > MAX_SEGMENT_LENGTH ? sanitized.substring(0, MAX_SEGMENT_LENGTH) : sanitized;
        return StorageKeySegments.isWindowsDeviceName(bounded) ? "_" + bounded : bounded;
    }
}
