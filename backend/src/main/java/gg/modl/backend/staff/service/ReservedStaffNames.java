package gg.modl.backend.staff.service;

import org.jspecify.annotations.Nullable;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class ReservedStaffNames {
    static final String RESERVED_CODE = "STAFF_USERNAME_RESERVED";
    static final String RESERVED_MESSAGE = "This username is reserved. Please choose another one.";
    private static final Set<String> RESERVED =
        Set.of("console", "system", "server", "modl", "ai", "aimoderator", "automod", "unknown", "unknownstaff");
    private static final Pattern NOT_LETTER_OR_DIGIT = Pattern.compile("[^\\p{L}\\p{N}]");
    private static final String OWNER_NAME = compatibilityLettersAndDigits(SuperAdminStaffSynthesizer.SUPER_ADMIN_USERNAME);

    private ReservedStaffNames() {
    }

    static boolean isReservedFor(@Nullable String username, UsernameHolder holder) {
        if (username == null) {
            return false;
        }
        String folded = compatibilityLettersAndDigits(username);
        return RESERVED.contains(folded) || (holder == UsernameHolder.STAFF && OWNER_NAME.equals(folded));
    }

    private static String compatibilityLettersAndDigits(String username) {
        String compatible = Normalizer.normalize(username, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return NOT_LETTER_OR_DIGIT.matcher(compatible).replaceAll("");
    }
}
