package gg.modl.backend.storage.service;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.util.ByteFormatUtil;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.StorageKeySegments;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StorageNamespace;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class MediaValidationService {
    private static final Set<String> DANGEROUS_EXTENSIONS = Set.of(
        ".exe", ".bat", ".cmd", ".com", ".msi", ".scr", ".pif",
        ".js", ".vbs", ".wsf", ".jar", ".sh", ".ps1", ".php",
        ".asp", ".aspx", ".jsp", ".cgi", ".pl", ".py", ".rb",
        ".html", ".htm", ".svg", ".xhtml"
    );

    private final StorageLimitPolicy storageLimitPolicy;

    public Optional<String> rejectionOf(String fileName, String contentType, long fileSize, String uploadType,
                                        boolean anonymous) {
        if (fileName == null || fileName.isBlank()) {
            return Optional.of("File name is required");
        }
        if (contentType == null || contentType.isBlank()) {
            return Optional.of("Content type is required");
        }
        Optional<String> dangerous = dangerousExtension(fileName);
        if (dangerous.isPresent()) {
            log.warn("Blocked a presign request for a file ending in {}", dangerous.get());
            return Optional.of("File type not allowed");
        }
        Optional<MediaCategory> category = MediaCategory.fromUploadType(uploadType);
        if (category.isEmpty()) {
            return Optional.of("Invalid upload type");
        }
        if (!category.get().allows(contentType)) {
            return Optional.of("File type not allowed for " + uploadType + ". Allowed: " + category.get().contentTypes());
        }
        long maxSize = anonymous
            ? storageLimitPolicy.maxPublicUploadBytes(category.get())
            : storageLimitPolicy.maxUploadBytes(category.get());
        if (fileSize > maxSize) {
            return Optional.of("File exceeds maximum size of " + ByteFormatUtil.formatCompact(maxSize));
        }
        if (fileSize <= 0) {
            return Optional.of("Invalid file size");
        }
        return Optional.empty();
    }

    public static Optional<String> dangerousExtension(String fileName) {
        String lowerName = fileName.toLowerCase(Locale.ROOT);
        return DANGEROUS_EXTENSIONS.stream().filter(lowerName::endsWith).findFirst();
    }

    public Map<String, List<String>> supportedTypes() {
        return perCategory(MediaCategory::contentTypes);
    }

    public long maxUploadBytes(MediaCategory category) {
        return storageLimitPolicy.maxUploadBytes(category);
    }

    public Map<String, Long> sizeLimits() {
        return perCategory(storageLimitPolicy::maxUploadBytes);
    }

    public Map<String, Long> publicSizeLimits() {
        return perCategory(storageLimitPolicy::maxPublicUploadBytes);
    }

    private static <T> Map<String, T> perCategory(Function<MediaCategory, T> value) {
        Map<String, T> values = new LinkedHashMap<>();
        for (MediaCategory category : MediaCategory.values()) {
            values.put(category.configKey(), value.apply(category));
        }
        return values;
    }

    public boolean isKeyInNamespace(String key) {
        if (key == null || !key.startsWith(StorageNamespace.KEY_PREFIX)) {
            return false;
        }
        return StorageKeySegments.isCanonical(key);
    }

    public void assertKeyInNamespace(String key) {
        if (!isKeyInNamespace(key)) {
            throw new ForbiddenException("Access denied");
        }
    }

    public @Nullable String extractEntityId(String key) {
        String[] parts = key.split("/");
        return parts.length >= 4 ? parts[2] : null;
    }
}
