package gg.modl.backend.transcription.protocol;

import gg.modl.backend.ai.http.AiRequestBody.BinaryContent;

public record TranscriptionAudio(String contentType, String fileName, BinaryContent content, long durationMs) {
    public static final String OGG = "audio/ogg";
    public static final String WAV = "audio/wav";
}
