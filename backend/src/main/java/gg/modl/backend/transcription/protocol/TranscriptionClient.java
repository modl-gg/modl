package gg.modl.backend.transcription.protocol;

import gg.modl.backend.ai.model.AiDeadline;
import gg.modl.backend.ai.protocol.AiCallFailedException;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.provider.TranscriptionProtocol;

public interface TranscriptionClient {
    TranscriptionProtocol protocol();

    TranscriptSegments transcribe(TranscriptionConnection connection, TranscriptionRequest request, AiDeadline deadline)
        throws AiCallFailedException;
}
