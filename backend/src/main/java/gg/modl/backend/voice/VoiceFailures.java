package gg.modl.backend.voice;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ForbiddenException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ServiceUnavailableException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import java.time.Duration;

public final class VoiceFailures {
    public static final String VOICE_CLIP_NOT_FOUND = "VOICE_CLIP_NOT_FOUND";
    public static final String VOICE_UPLOAD_MISSING = "VOICE_UPLOAD_MISSING";
    public static final String VOICE_FILE_INVALID = "VOICE_FILE_INVALID";
    public static final String VOICE_UPLOAD_EXPIRED = "VOICE_UPLOAD_EXPIRED";
    public static final String VOICE_UPLOAD_FAILED = "VOICE_UPLOAD_FAILED";
    public static final String VOICE_VALIDATION_UNAVAILABLE = "VOICE_VALIDATION_UNAVAILABLE";
    public static final String VOICE_CAPTURE_REQUEST_INVALID = "VOICE_CAPTURE_REQUEST_INVALID";
    public static final String VOICE_SHARE_NOT_FOUND = "VOICE_SHARE_NOT_FOUND";
    public static final String VOICE_EXPORT_NOT_FOUND = "VOICE_EXPORT_NOT_FOUND";
    public static final String VOICE_SEGMENT_INVALID = "VOICE_SEGMENT_INVALID";
    public static final String VOICE_SEGMENT_SPEAKER_REFUSED = "VOICE_SEGMENT_SPEAKER_REFUSED";
    public static final String VOICE_EVIDENCE_DISABLED = "VOICE_EVIDENCE_DISABLED";
    public static final String VOICE_CLIP_NOT_PRESERVABLE = "VOICE_CLIP_NOT_PRESERVABLE";
    public static final String VOICE_CLIP_NOT_PRESERVED = "VOICE_CLIP_NOT_PRESERVED";
    public static final String VOICE_CLIP_PRESERVED = "VOICE_CLIP_PRESERVED";
    public static final String VOICE_TARGET_EXEMPT = "VOICE_TARGET_EXEMPT";
    public static final String VOICE_CAPTURE_TICKET_MISMATCH = "VOICE_CAPTURE_TICKET_MISMATCH";
    public static final String VOICE_LABEL_INVALID = "VOICE_LABEL_INVALID";
    public static final String VOICE_CLIP_CHANGED = "VOICE_CLIP_CHANGED";

    private VoiceFailures() {
    }

    public static ResourceNotFoundException clipNotFound() {
        return new ResourceNotFoundException("Voice clip not found", VOICE_CLIP_NOT_FOUND);
    }

    public static ConflictException clipChanged() {
        return new ConflictException("The voice clip has changed. Check it and try again.", VOICE_CLIP_CHANGED);
    }

    public static ValidationException uploadMissing() {
        return new ValidationException("The voice clip was not uploaded", VOICE_UPLOAD_MISSING);
    }

    public static ValidationException fileInvalid() {
        return new ValidationException("The uploaded file is not a valid voice clip", VOICE_FILE_INVALID);
    }

    public static ConflictException uploadExpired() {
        return new ConflictException("The voice clip upload has expired", VOICE_UPLOAD_EXPIRED);
    }

    public static ConflictException uploadFailed() {
        return new ConflictException("The voice clip upload failed", VOICE_UPLOAD_FAILED);
    }

    public static ServiceUnavailableException validationUnavailable(Duration retryAfter) {
        return new ServiceUnavailableException("The voice clip cannot be checked right now", VOICE_VALIDATION_UNAVAILABLE, retryAfter);
    }

    public static ForbiddenException captureRequestInvalid() {
        return new ForbiddenException("The voice clip does not answer a capture request for this server", VOICE_CAPTURE_REQUEST_INVALID);
    }

    public static ConflictException evidenceDisabled() {
        return new ConflictException("Voice evidence is off on this instance", VOICE_EVIDENCE_DISABLED);
    }

    public static ConflictException targetExempt() {
        return new ConflictException("The player is exempt from voice capture", VOICE_TARGET_EXEMPT);
    }

    public static ValidationException captureTicketMismatch() {
        return new ValidationException("The ticket does not report this player", VOICE_CAPTURE_TICKET_MISMATCH);
    }

    public static ConflictException notPreservable() {
        return new ConflictException("Only a complete voice clip can be preserved", VOICE_CLIP_NOT_PRESERVABLE);
    }

    public static ConflictException notPreserved() {
        return new ConflictException("The voice clip is not preserved", VOICE_CLIP_NOT_PRESERVED);
    }

    public static ConflictException clipPreserved() {
        return new ConflictException("A kept voice clip must be released before it is deleted", VOICE_CLIP_PRESERVED);
    }

    public static ValidationException labelInvalid() {
        return new ValidationException("The labels are empty or name a track the voice clip does not have", VOICE_LABEL_INVALID);
    }

    public static ResourceNotFoundException shareNotFound() {
        return new ResourceNotFoundException("Voice clip not found", VOICE_SHARE_NOT_FOUND);
    }

    public static ResourceNotFoundException exportNotFound() {
        return new ResourceNotFoundException("The voice data export expired", VOICE_EXPORT_NOT_FOUND);
    }

    public static ValidationException segmentInvalid() {
        return new ValidationException("The voice segment is not valid", VOICE_SEGMENT_INVALID);
    }

    public static ForbiddenException segmentSpeakerRefused() {
        return new ForbiddenException("Voice segments are not accepted for this speaker", VOICE_SEGMENT_SPEAKER_REFUSED);
    }
}
