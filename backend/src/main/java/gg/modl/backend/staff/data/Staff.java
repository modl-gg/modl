package gg.modl.backend.staff.data;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class Staff {
    public static final String DEFAULT_DATE_FORMAT = "MMM D, YYYY";
    public static final List<String> DATE_FORMATS = List.of(DEFAULT_DATE_FORMAT, "MM/DD/YYYY", "DD/MM/YYYY", "YYYY-MM-DD");

    public static boolean isSupportedDateFormat(@Nullable String dateFormat) {
        return supportedDateFormat(dateFormat).isPresent();
    }

    public static String supportedDateFormatOrDefault(@Nullable String dateFormat) {
        return supportedDateFormat(dateFormat).orElse(DEFAULT_DATE_FORMAT);
    }

    private static Optional<String> supportedDateFormat(@Nullable String dateFormat) {
        return DATE_FORMATS.stream().filter(format -> format.equals(dateFormat)).findFirst();
    }

    private @Nullable String id;

    private String email;

    private String username;

    private @Nullable String roleId;

    private @Nullable String assignedMinecraftUuid;

    private @Nullable String assignedMinecraftUsername;

    @Builder.Default
    private boolean minecraftLinkConfirmed = false;

    @Builder.Default
    private String language = "en";

    @Builder.Default
    private String dateFormat = DEFAULT_DATE_FORMAT;

    private @Nullable String twoFactorTokenHash;

    private @Nullable String twoFactorTokenIp;

    private @Nullable Long twoFactorTokenCreatedAt;

    @Builder.Default
    private boolean twoFactorPendingDelivery = false;

    private @Nullable String twoFactorSessionIp;

    private @Nullable Long twoFactorSessionExpiresAt;

    private @Nullable Instant lastSeen;

    private Instant createdAt;

    private Instant updatedAt;

    public String requireId() {
        if (id == null) {
            throw new IllegalStateException("The configured owner without a staff record has no staff id");
        }
        return id;
    }
}
