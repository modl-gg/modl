package gg.modl.backend.ticket.content;

import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.storage.UploadFormat;
import gg.modl.backend.storage.service.StorageKeyUtils;
import gg.modl.backend.storage.service.StoredObjectUrlResolver;
import gg.modl.backend.ticket.media.VisitorUploadFolders;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TicketContentService {
    public static final String NOT_UPLOADED_CODE = "ATTACHMENT_NOT_UPLOADED";
    private static final String NOT_UPLOADED_MESSAGE = "Files must be uploaded here; links cannot be attached as files";
    private static final String UNKNOWN_FILE_TYPE = "application/octet-stream";
    private static final String FILE_NAME = "fileName";
    private static final String FILE_TYPE = "fileType";

    private final StoredObjectUrlResolver urlResolver;

    public String buildTicketContent(@Nullable String description, String formMessage) {
        return description == null || description.isBlank()
            ? formMessage
            : ("**Description:** " + description + "\n\n" + formMessage).trim();
    }

    public String buildFormDataContent(@Nullable Map<String, Object> formData, Map<String, String> fieldLabels) {
        if (formData == null || formData.isEmpty()) {
            return "";
        }

        StringBuilder content = new StringBuilder();
        for (Map.Entry<String, Object> entry : formData.entrySet()) {
            if (TicketDataKeys.CONTACT_FORM_KEYS.contains(entry.getKey())) {
                continue;
            }
            String answer = FormAnswerText.of(entry.getValue());
            if (!answer.isBlank()) {
                String heading = FormFieldLabels.heading(FormFieldLabels.resolve(entry.getKey(), fieldLabels));
                content.append("**").append(heading).append("** ").append(answer).append("\n\n");
            }
        }
        return content.toString().trim();
    }

    public List<Object> normalizeAttachments(@Nullable List<Object> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            return new ArrayList<>();
        }

        List<Object> normalized = new ArrayList<>();

        for (Object attachment : attachments) {
            if (attachment == null) {
                continue;
            }

            if (attachment instanceof String attachmentUrl) {
                String trimmedUrl = attachmentUrl.trim();
                if (trimmedUrl.isBlank() || !isAttachableUrl(trimmedUrl)) {
                    continue;
                }
                normalized.add(createAttachmentFromUrl(trimmedUrl));
                continue;
            }

            if (attachment instanceof Map<?, ?> mapAttachment) {
                Map<String, Object> normalizedMap = new LinkedHashMap<>();
                for (Map.Entry<?, ?> entry : mapAttachment.entrySet()) {
                    if (entry.getKey() != null) {
                        normalizedMap.put(entry.getKey().toString(), entry.getValue());
                    }
                }

                Object urlValue = normalizedMap.get("url");
                if (urlValue == null || urlValue.toString().isBlank()) {
                    continue;
                }

                String url = urlValue.toString().trim();
                if (!isAttachableUrl(url)) {
                    continue;
                }
                normalizedMap.put("url", url);
                normalizedMap.putIfAbsent(FILE_NAME, extractFileName(url));
                normalizedMap.putIfAbsent(FILE_TYPE, inferFileType(url));
                normalizedMap.putIfAbsent("fileSize", 0);
                normalized.add(normalizedMap);
                continue;
            }

            normalized.add(attachment);
        }

        return dedupeAttachments(normalized);
    }

    public List<Object> visitorAttachments(@Nullable List<Object> attachments, VisitorUploadFolders folders) {
        if (attachments == null || attachments.isEmpty()) {
            return new ArrayList<>();
        }
        attachments.forEach(attachment -> visitorKey(attachment, folders));
        return normalizeAttachments(attachments).stream()
            .map(attachment -> namedAsStored(attachment, visitorKey(attachment, folders)))
            .collect(Collectors.toCollection(ArrayList::new));
    }

    public List<Object> visitorFilesIn(@Nullable Object answer, VisitorUploadFolders folders) {
        List<Object> given = switch (answer) {
            case String url -> List.of(url);
            case Collection<?> files -> new ArrayList<>(files);
            case null, default -> List.of();
        };
        boolean hasFile = given.stream().map(AttachmentUrls::of).filter(Objects::nonNull).anyMatch(this::isAttachableUrl);
        return hasFile ? visitorAttachments(given, folders) : List.of();
    }

    private String visitorKey(@Nullable Object attachment, VisitorUploadFolders folders) {
        return Optional.ofNullable(AttachmentUrls.of(attachment)).flatMap(urlResolver::keyOf).filter(folders::contain)
            .orElseThrow(() -> new ValidationException(NOT_UPLOADED_MESSAGE, NOT_UPLOADED_CODE));
    }

    private static Object namedAsStored(Object attachment, String key) {
        Map<String, Object> file = new LinkedHashMap<>();
        if (attachment instanceof Map<?, ?> details) {
            details.forEach((name, value) -> file.put(name.toString(), value));
        }
        String storedName = StorageKeyUtils.originalFileName(key);
        Optional<UploadFormat> format = UploadFormat.ofFileName(storedName);
        boolean sameFormat = file.get(FILE_NAME) instanceof String claimed && UploadFormat.ofFileName(claimed).equals(format);
        if (!sameFormat) {
            file.put(FILE_NAME, storedName);
        }
        file.put(FILE_TYPE, format.map(UploadFormat::contentType).orElse(UNKNOWN_FILE_TYPE));
        return file;
    }

    public List<Object> openingAttachments(List<Object> attachments) {
        List<Object> distinct = dedupeAttachments(attachments);
        TicketInputLimits.requireAttachments(distinct);
        return distinct;
    }

    @Nullable
    public String legacyFormDataEmail(@Nullable Map<String, Object> formData) {
        if (formData == null || formData.isEmpty()) {
            return null;
        }

        Object legacyEmail = formData.containsKey(TicketDataKeys.FORM_CONTACT_EMAIL)
                             ? formData.get(TicketDataKeys.FORM_CONTACT_EMAIL)
                             : formData.get(TicketDataKeys.FORM_EMAIL);
        if (legacyEmail == null) {
            return null;
        }

        return EmailAddressUtil.normalizeIfValid(legacyEmail.toString());
    }

    private List<Object> dedupeAttachments(List<Object> attachments) {
        List<Object> deduped = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();

        for (Object attachment : attachments) {
            String url = AttachmentUrls.of(attachment);
            if (url != null && !seenUrls.add(url)) {
                continue;
            }
            deduped.add(attachment);
        }

        return deduped;
    }

    private boolean isAttachableUrl(String value) {
        return isHttpUrl(value) || urlResolver.keyOf(value).isPresent();
    }

    private boolean isHttpUrl(String value) {
        return value != null
            && (value.regionMatches(true, 0, "https://", 0, 8)
                || value.regionMatches(true, 0, "http://", 0, 7));
    }

    private Map<String, Object> createAttachmentFromUrl(String url) {
        Map<String, Object> attachment = new LinkedHashMap<>();
        attachment.put("url", url);
        attachment.put(FILE_NAME, extractFileName(url));
        attachment.put(FILE_TYPE, inferFileType(url));
        attachment.put("fileSize", 0);
        return attachment;
    }

    private String extractFileName(String url) {
        if (url == null || url.isBlank()) {
            return "attachment";
        }

        String cleanedUrl = url.split("\\?")[0];
        int lastSlashIndex = cleanedUrl.lastIndexOf('/');
        if (lastSlashIndex >= 0 && lastSlashIndex < cleanedUrl.length() - 1) {
            return cleanedUrl.substring(lastSlashIndex + 1);
        }
        return "attachment";
    }

    private String inferFileType(String url) {
        return UploadFormat.ofFileName(extractFileName(url)).map(UploadFormat::contentType).orElse(UNKNOWN_FILE_TYPE);
    }
}
