package gg.modl.backend.transcription.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.transcription.provider.TranscriptionProviderDefinition;
import gg.modl.backend.transcription.transcript.ClipTranscription;
import gg.modl.backend.transcription.transcript.TrackTranscriptState;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.transcription.transcript.VoiceTranscriptService;
import gg.modl.proto.modl.v1.TranscriptStatus;
import gg.modl.proto.modl.v1.VoiceTranscriptResponse;
import gg.modl.proto.modl.v1.VoiceTranscriptSegment;
import gg.modl.proto.modl.v1.VoiceTranscriptTrack;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

public final class VoiceTranscriptProtoMapper {
    private VoiceTranscriptProtoMapper() {
    }

    public static VoiceTranscriptResponse toResponse(VoiceTranscriptService.TranscriptView view,
                                                     Function<String, Optional<TranscriptionProviderDefinition>> providers) {
        ClipTranscription transcription = view.transcription();
        VoiceTranscriptResponse.Builder response = VoiceTranscriptResponse.newBuilder()
            .setClipId(transcription.clipId())
            .setRevision(view.clip().revision())
            .setTranscriptionAvailable(view.transcriptionAvailable());
        for (int index = 0; index < view.clip().trackCount(); index++) {
            response.addTracks(track(transcription, index, providers));
        }
        transcription.transcripts().forEach(transcript -> response.addAllSegments(segments(transcript)));
        return response.build();
    }

    public static TranscriptStatus status(TrackTranscriptState state) {
        return switch (state) {
            case NOT_REQUESTED -> TranscriptStatus.TRANSCRIPT_STATUS_NOT_REQUESTED;
            case QUEUED -> TranscriptStatus.TRANSCRIPT_STATUS_QUEUED;
            case RUNNING -> TranscriptStatus.TRANSCRIPT_STATUS_RUNNING;
            case DONE -> TranscriptStatus.TRANSCRIPT_STATUS_DONE;
            case FAILED -> TranscriptStatus.TRANSCRIPT_STATUS_FAILED;
            case SKIPPED -> TranscriptStatus.TRANSCRIPT_STATUS_SKIPPED;
        };
    }

    public static List<VoiceTranscriptSegment> segments(VoiceTranscript transcript) {
        List<VoiceTranscriptSegment> segments = new ArrayList<>(transcript.lines().size());
        for (TranscriptLine line : transcript.lines()) {
            segments.add(VoiceTranscriptSegment.newBuilder()
                .setTrackIndex(transcript.trackIndex())
                .setSegmentIndex(line.index())
                .setLineKey(line.key())
                .setStartMs(Math.toIntExact(Math.clamp(line.startMs(), 0L, Integer.MAX_VALUE)))
                .setEndMs(Math.toIntExact(Math.clamp(line.endMs(), 0L, Integer.MAX_VALUE)))
                .setText(line.text())
                .setLowConfidence(line.lowConfidence())
                .setModelTranscript(transcript.modelTranscriber())
                .build());
        }
        return segments;
    }

    private static VoiceTranscriptTrack track(ClipTranscription transcription, int index,
                                              Function<String, Optional<TranscriptionProviderDefinition>> providers) {
        VoiceTranscriptTrack.Builder track = VoiceTranscriptTrack.newBuilder()
            .setTrackIndex(index)
            .setStatus(status(transcription.state(index)));
        transcription.transcript(index).ifPresent(transcript -> {
            track.setProviderName(providers.apply(transcript.provider()).map(TranscriptionProviderDefinition::displayName)
                    .orElse(transcript.provider()))
                .setModel(transcript.model())
                .setFullTrack(transcript.fullTrack())
                .setTranscribedAt(toTimestamp(transcript.createdAt()));
            if (transcript.language() != null) {
                track.setLanguage(transcript.language());
            }
        });
        return track.build();
    }
}
