package gg.modl.backend.transcription.audio;

public final class AudioFormatException extends Exception {
    public AudioFormatException(String message) {
        super(message, null, false, false);
    }

    public AudioFormatException(String message, Throwable cause) {
        super(message, cause, false, false);
    }
}
