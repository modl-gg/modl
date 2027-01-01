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
    private static final Pattern TRAILING_DOTS = Pattern.compile("\\.+$");
    private static final Pattern UNIQUE_PREFIX = Pattern.compile("^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}-(?=.)");
    private static final int MAX_SEGMENT_LENGTH = 128;
    private static final int MAX_EXTENSION_LENGTH = 16;
    private static final String UNNAMED_FILE = "upload.bin";
    private static final String UNCATEGORIZED = "other";

    private StorageKeyUtils() {
    }

    public static String buildKey(MediaCategory category, String fileName, @Nullable String entityId) {
        return buildKey(category.writeFolder(), fileName, entityId);
    }

    public static String buildKey(String uploadType, String fileName, @Nullable String entityId) {
        String safeUploadType = sanitizeSegment(uploadType, "other");
        String safeFileName = storedFileName(fileName);

        if (entityId != null && !entityId.isBlank()) {
            String folder = MediaCategory.fromUploadType(safeUploadType).map(MediaCategory::entityFolder).orElse(safeUploadType);
            return entityPrefix(folder, entityId) + UUID.randomUUID() + "-" + safeFileName;
        }

        int dotIndex = safeFileName.lastIndexOf('.');
        return uniqueKey(uploadType, dotIndex >= 0 ? safeFileName.substring(dotIndex) : "");
    }

    public static String entityPrefix(MediaCategory category, String entityId) {
        return entityPrefix(category.entityFolder(), entityId);
    }

    private static String entityPrefix(String folder, String entityId) {
        String safeEntityId = sanitizeSegment(TempUploadKeys.canonicalEntityId(entityId), UUID.randomUUID().toString());
        return StorageNamespace.KEY_PREFIX + folder + "/" + safeEntityId + "/";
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

    public static String originalFileName(String key) {
        return UNIQUE_PREFIX.matcher(extractFileName(key)).replaceFirst("");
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

    public static String storedFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return UNNAMED_FILE;
        }

        String basename = fileName.replace('\\', '/');
        int slashIndex = basename.lastIndexOf('/');
        if (slashIndex >= 0) {
            basename = basename.substring(slashIndex + 1);
        }

        String sanitized = withoutTrailingDots(allowedCharacters(basename));
        if (sanitized.isBlank()) {
            return UNNAMED_FILE;
        }
        String extension = shortExtensionOf(sanitized);
        String base = sanitized.substring(0, sanitized.length() - extension.length());
        return withoutDeviceName(withoutTrailingDots(capped(base, MAX_SEGMENT_LENGTH - extension.length()) + extension));
    }

    private static String shortExtensionOf(String fileName) {
        int dotIndex = fileName.lastIndexOf('.');
        return dotIndex > 0 && fileName.length() - dotIndex <= MAX_EXTENSION_LENGTH ? fileName.substring(dotIndex) : "";
    }

    private static String sanitizeSegment(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }

        String sanitized = allowedCharacters(value);
        return sanitized.isBlank() ? fallback : withoutDeviceName(capped(sanitized, MAX_SEGMENT_LENGTH));
    }

    private static String allowedCharacters(String value) {
        return LEADING_DOTS.matcher(DISALLOWED_CHARACTERS.matcher(value).replaceAll("_")).replaceFirst("");
    }

    private static String withoutTrailingDots(String value) {
        return TRAILING_DOTS.matcher(value).replaceFirst("");
    }

    private static String capped(String value, int maxLength) {
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }

    private static String withoutDeviceName(String segment) {
        return StorageKeySegments.isWindowsDeviceName(segment) ? "_" + segment : segment;
    }
}
