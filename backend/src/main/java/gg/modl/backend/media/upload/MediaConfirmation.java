package gg.modl.backend.media.upload;

public enum MediaConfirmation {
    CONFIRMED,
    NOT_FOUND,
    UPLOAD_MISSING,
    FILE_INVALID,
    TARGET_EXEMPT,
    RESERVATION_LAPSED,
    ALREADY_FAILED,
    TRY_AGAIN;

    public boolean settled() {
        return switch (this) {
            case CONFIRMED, UPLOAD_MISSING, FILE_INVALID, TARGET_EXEMPT, RESERVATION_LAPSED, ALREADY_FAILED -> true;
            case NOT_FOUND, TRY_AGAIN -> false;
        };
    }
}
