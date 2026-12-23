package gg.modl.backend.ai.analysis;

import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.ticket.data.Ticket;
import gg.modl.backend.transcription.transcript.TranscriptLine;
import gg.modl.backend.transcription.transcript.VoiceTranscript;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class ReportEvidenceAssembler {
    private static final String CHAT_REF_PREFIX = "L";
    private static final String VOICE_REF_PREFIX = "V";

    public ReportEvidence assemble(Ticket ticket) {
        return assemble(ticket, true, ReportVoice.NONE);
    }

    public ReportEvidence assemble(Ticket ticket, boolean includeChat, ReportVoice voice) {
        SpeakerHandles handles = SpeakerHandles.forSubject(ticket.getReportedPlayer());
        List<EvidenceLine> lines = new ArrayList<>();
        if (includeChat) {
            lines.addAll(chatLines(ticket, handles));
        }
        lines.addAll(voiceLines(ticket, handles, voice));
        lines.sort(Comparator.comparingLong(EvidenceLine::timeMs));
        return new ReportEvidence(lines);
    }

    private static List<EvidenceLine> chatLines(Ticket ticket, SpeakerHandles handles) {
        List<Ticket.ChatMessage> messages = ticket.getChatMessages() == null ? List.of() : ticket.getChatMessages();
        List<EvidenceLine> lines = new ArrayList<>();
        for (int index = 0; index < messages.size(); index++) {
            Ticket.ChatMessage message = messages.get(index);
            String content = message.getContent();
            if (content == null || content.isBlank()) {
                continue;
            }
            lines.add(new ChatLineEvidence(CHAT_REF_PREFIX + (lines.size() + 1), index, epochMillis(message.getTimestamp()),
                handles.handleOf(message.getSender()), content));
        }
        return lines;
    }

    private static List<EvidenceLine> voiceLines(Ticket ticket, SpeakerHandles handles, ReportVoice voice) {
        List<EvidenceLine> lines = new ArrayList<>();
        for (ReportVoice.Clip clip : voice.clips()) {
            long clipStart = clip.clip().createdAt().toEpochMilli() - clip.clip().durationMs();
            for (VoiceTranscript transcript : clip.transcription().transcripts()) {
                Optional<VoiceClipSpeaker> speaker = speaker(clip, transcript.trackIndex());
                if (speaker.isEmpty()) {
                    continue;
                }
                String handle = handleOf(ticket, handles, voice, speaker.get());
                for (TranscriptLine line : transcript.lines()) {
                    String text = EvidenceText.displayable(line.text());
                    if (text.isEmpty()) {
                        continue;
                    }
                    lines.add(new VoiceLineEvidence(VOICE_REF_PREFIX + (lines.size() + 1), clip.clip().id(),
                        speaker.get().speakerUuid(), line.index(), Math.max(1L, clipStart + line.startMs()), clipStart + line.endMs(), handle, text,
                        trust(clip.clip(), transcript, line)));
                }
            }
        }
        return lines;
    }

    private static Optional<VoiceClipSpeaker> speaker(ReportVoice.Clip clip, int trackIndex) {
        return clip.speakers().stream().filter(speaker -> speaker.trackIndex() == trackIndex).findFirst();
    }

    private static String handleOf(Ticket ticket, SpeakerHandles handles, ReportVoice voice, VoiceClipSpeaker speaker) {
        String uuid = speaker.speakerUuid();
        if (Objects.equals(uuid, UuidUtils.normalizeIfPresent(ticket.getReportedPlayerUuid()))) {
            return SpeakerHandles.SUBJECT;
        }
        return handles.handleOf(voice.speakerNames().getOrDefault(uuid, uuid));
    }

    static VoiceSegmentTrust trust(VoiceClip clip, VoiceTranscript transcript, TranscriptLine line) {
        return new VoiceSegmentTrust(clip.uploaderScope() == ServerKeyScope.FULL, transcript.segmentTimestamps(),
            transcript.speechProbability(), transcript.modelTranscriber(), line.noSpeechProbability(), line.lowConfidence(), line.mostlyHintTerms());
    }

    private static long epochMillis(@Nullable Instant timestamp) {
        return timestamp == null ? 0L : timestamp.toEpochMilli();
    }
}
