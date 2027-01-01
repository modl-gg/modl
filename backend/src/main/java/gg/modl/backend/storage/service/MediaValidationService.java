package gg.modl.backend.storage.service;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.util.ByteFormatUtil;
import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.StorageKeySegments;
import gg.modl.backend.storage.StorageLimitPolicy;
import gg.modl.backend.storage.StorageNamespace;
import gg.modl.backend.storage.UploadFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MediaValidationService {
    private final StorageLimitPolicy storageLimitPolicy;

    public Optional<String> rejectionOf(String fileName, String contentType, long fileSize, String uploadType,
                                        boolean anonymous) {
        if (fileName == null || fileName.isBlank()) {
            return Optional.of("File name is required");
        }
        if (contentType == null || contentType.isBlank()) {
            return Optional.of("Content type is required");
        }
        Optional<MediaCategory> category = MediaCategory.fromUploadType(uploadType);
        if (category.isEmpty()) {
            return Optional.of("Invalid upload type");
        }
        Optional<UploadFormat> format = UploadFormat.ofFileName(StorageKeyUtils.storedFileName(fileName))
            .filter(category.get()::allows);
        if (format.isEmpty()) {
            return Optional.of("File type not allowed for " + uploadType + ". Allowed: " + endings(category.get()));
        }
        if (!format.get().contentType().equals(contentType)) {
            return Optional.of("The content type of this file must be " + format.get().contentType());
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

    private static String endings(MediaCategory category) {
        return category.formats().stream().flatMap(format -> format.endings().stream()).map(ending -> "." + ending)
            .collect(Collectors.joining(", "));
    }

    public Map<String, List<UploadFormat>> supportedFormats() {
        return perCategory(MediaCategory::formats);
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
