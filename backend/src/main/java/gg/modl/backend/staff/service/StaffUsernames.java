package gg.modl.backend.staff.service;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffInsertOutcome;
import gg.modl.backend.staff.repository.StaffRepository;

final class StaffUsernames {
    static final int ATTEMPTS = 5;
    static final String NEUTRAL = "Staff";
    private static final String SUFFIX_SEPARATOR = "_";
    private static final int FIRST_SUFFIX_NUMBER = 2;
    static final String INVALID_CODE = "STAFF_USERNAME_INVALID";
    static final String TAKEN_CODE = "STAFF_USERNAME_TAKEN";
    private static final String INVALID_MESSAGE = "A username cannot be blank or contain control or invisible characters";
    private static final String TAKEN_MESSAGE = "Username already in use";

    private StaffUsernames() {
    }

    static String normalized(String requested) {
        String username = requested.strip();
        if (!isAcceptable(username)) {
            throw new ValidationException(INVALID_MESSAGE, INVALID_CODE);
        }
        return username;
    }

    static void requireUnreserved(String username, UsernameHolder holder) {
        if (ReservedStaffNames.isReservedFor(username, holder)) {
            throw new ValidationException(ReservedStaffNames.RESERVED_MESSAGE, ReservedStaffNames.RESERVED_CODE);
        }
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
