package gg.modl.backend.ai.analysis;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.transcription.transcript.ClipTranscription;
import gg.modl.backend.transcription.transcript.ClipTranscripts;
import gg.modl.backend.voice.data.VoiceClip;
import gg.modl.backend.voice.data.VoiceClipSpeaker;
import gg.modl.backend.voice.repository.VoiceClipRepository;
import gg.modl.backend.voice.service.VoicePlayerNames;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReportVoiceLoader {
    private final TicketMediaRepository ticketMedia;
    private final VoiceClipRepository clips;
    private final ClipTranscripts transcripts;
    private final VoicePlayerNames names;
    private final UnitOfWork unitOfWork;

    public ReportVoice load(String ticketId) {
        Loaded loaded = unitOfWork.read(() -> {
            List<String> clipIds = ticketMedia.listByTicket(ticketId).stream()
                .filter(media -> media.kind() == MediaKind.VOICE)
                .map(TicketMedia::mediaId)
                .distinct()
                .toList();
            if (clipIds.isEmpty()) {
                return new Loaded(List.of(), Map.of());
            }
            return new Loaded(clips.findByIds(clipIds), clips.speakersOf(clipIds));
        });
        if (loaded.clips().isEmpty()) {
            return ReportVoice.NONE;
        }
        List<String> clipIds = loaded.clips().stream().map(VoiceClip::id).toList();
        Map<String, ClipTranscription> transcriptions = transcripts.of(clipIds);
        Set<String> uuids = new LinkedHashSet<>();
        List<ReportVoice.Clip> found = new ArrayList<>();
        for (VoiceClip clip : loaded.clips()) {
            List<VoiceClipSpeaker> speakers = loaded.speakers().getOrDefault(clip.id(), List.of());
            speakers.forEach(speaker -> uuids.add(speaker.speakerUuid()));
            found.add(new ReportVoice.Clip(clip, speakers, transcriptions.getOrDefault(clip.id(), ClipTranscription.none(clip.id()))));
        }
        return new ReportVoice(found, names.namesOf(uuids));
    }

    private record Loaded(List<VoiceClip> clips, Map<String, List<VoiceClipSpeaker>> speakers) {
    }
}
