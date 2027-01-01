package gg.modl.backend.staff.service;

import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.database.text.VisibleText;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.role.data.StaffRole;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffInsertOutcome;
import gg.modl.backend.staff.repository.StaffRepository;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class StaffUsernames {
    static final int ATTEMPTS = 5;
    static final String NEUTRAL = "Staff";
    private static final String SUFFIX_SEPARATOR = "_";
    private static final int FIRST_SUFFIX_NUMBER = 2;
    static final String INVALID_CODE = "STAFF_USERNAME_INVALID";
    static final String TAKEN_CODE = "STAFF_USERNAME_TAKEN";
    private static final String INVALID_MESSAGE =
        "A username can only contain letters, digits, single spaces, and the characters _ - .,"
            + " and no word can mix Latin with Cyrillic or Greek letters";
    private static final String TAKEN_MESSAGE = "Username already in use";
    private static final Pattern CHOSEN = Pattern.compile("(?:\\p{L}\\p{M}*|\\p{Nd}|[_.-])+(?: (?:\\p{L}\\p{M}*|\\p{Nd}|[_.-])+)*");
    private static final Pattern LINK = Pattern.compile("[\\p{L}\\p{M}\\p{Nd}]\\.\\p{L}{2,}");
    private static final Pattern LATIN = Pattern.compile("\\p{IsLatin}");
    private static final Pattern LATIN_LOOKALIKE = Pattern.compile("[\\p{IsCyrillic}\\p{IsGreek}]");
    private static final Pattern WORD_SEPARATOR = Pattern.compile(" ");

    private StaffUsernames() {
    }

    static String chosen(String requested) {
        String username = Normalizer.normalize(requested.strip(), Normalizer.Form.NFC);
        if (TextLimits.exceeds(username, RequestValidationLimits.STAFF_USERNAME_MAX_LENGTH) || VisibleText.hidesCharacters(username)
            || !CHOSEN.matcher(username).matches() || LINK.matcher(username).find()
            || mixesLookalikeAlphabets(username)) {
            throw new ValidationException(INVALID_MESSAGE, INVALID_CODE);
        }
        return username;
    }

    private static boolean mixesLookalikeAlphabets(String username) {
        return WORD_SEPARATOR.splitAsStream(username)
            .anyMatch(word -> LATIN.matcher(word).find() && LATIN_LOOKALIKE.matcher(word).find());
    }

    static void requireAvailable(String username, UsernameHolder holder, List<StaffRole> roles, Stream<Staff> others) {
        if (ReservedStaffNames.isReservedFor(username, holder) || ReservedStaffNames.isNameOfRole(username, holder, roles)) {
            throw new ValidationException(ReservedStaffNames.RESERVED_MESSAGE, ReservedStaffNames.RESERVED_CODE);
        }
        String look = lookOf(username);
        if (others.anyMatch(other -> look.equals(lookOf(other.getUsername())))) {
            throw taken();
        }
    }

    private static String lookOf(String username) {
        String folded = Normalizer.normalize(username, Normalizer.Form.NFKC).toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
        return Normalizer.normalize(folded, Normalizer.Form.NFKC);
    }

    static ConflictException taken() {
        return new ConflictException(TAKEN_MESSAGE, TAKEN_CODE);
    }

    static boolean isAcceptable(String username) {
        return !username.isEmpty() && username.equals(username.strip())
            && username.codePoints().allMatch(StaffUsernames::isPermitted);
    }

    private static boolean isPermitted(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                 Character.PRIVATE_USE, Character.SURROGATE, Character.UNASSIGNED -> false;
            default -> true;
        };
    }

    static StaffInsertOutcome insertWithFreeUsername(StaffRepository staffRepository, Staff staff, String baseUsername,
                                                     UsernameHolder holder) {
        StaffInsertOutcome outcome = StaffInsertOutcome.USERNAME_TAKEN;
        for (int attempt = 0; attempt < ATTEMPTS && outcome == StaffInsertOutcome.USERNAME_TAKEN; attempt++) {
            staff.setUsername(freeUsername(staffRepository, baseUsername, holder));
            outcome = staffRepository.insert(staff);
        }
        return outcome;
    }

    private static String freeUsername(StaffRepository staffRepository, String baseUsername, UsernameHolder holder) {
        String candidate = withSuffix(baseUsername, "");
        for (int number = FIRST_SUFFIX_NUMBER; isUnavailable(staffRepository, candidate, holder); number++) {
            candidate = withSuffix(baseUsername, SUFFIX_SEPARATOR + number);
        }
        return candidate;
    }

    private static boolean isUnavailable(StaffRepository staffRepository, String candidate, UsernameHolder holder) {
        return ReservedStaffNames.isReservedFor(candidate, holder) || staffRepository.existsByUsername(candidate);
    }

    private static String withSuffix(String baseUsername, String suffix) {
        int room = RequestValidationLimits.STAFF_USERNAME_MAX_LENGTH - suffix.length();
        return baseUsername.substring(0, Math.min(baseUsername.length(), room)) + suffix;
    }
}
