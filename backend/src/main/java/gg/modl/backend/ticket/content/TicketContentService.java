package gg.modl.backend.ticket.content;

import gg.modl.backend.email.EmailAddressUtil;
import gg.modl.backend.storage.service.StoredObjectUrlResolver;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TicketContentService {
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
                normalizedMap.putIfAbsent("fileName", extractFileName(url));
                normalizedMap.putIfAbsent("fileType", inferFileType(url));
                normalizedMap.putIfAbsent("fileSize", 0);
                normalized.add(normalizedMap);
                continue;
            }

            normalized.add(attachment);
        }

        return dedupeAttachments(normalized);
    }

    public List<Object> filesIn(@Nullable Object answer) {
        return switch (answer) {
            case String url -> normalizeAttachments(List.of(url));
            case Collection<?> files -> normalizeAttachments(new ArrayList<>(files)).stream().filter(Map.class::isInstance).toList();
            case null, default -> List.of();
        };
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
        attachment.put("fileName", extractFileName(url));
        attachment.put("fileType", inferFileType(url));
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
        String fileName = extractFileName(url).toLowerCase(Locale.ROOT);
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex == fileName.length() - 1) {
            return "application/octet-stream";
        }

        String extension = fileName.substring(dotIndex + 1);
        return switch (extension) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "mp4" -> "video/mp4";
            case "webm" -> "video/webm";
            case "mov" -> "video/quicktime";
            case "mkv" -> "video/x-matroska";
            case "pdf" -> "application/pdf";
            default -> "application/octet-stream";
        };
    }
}
