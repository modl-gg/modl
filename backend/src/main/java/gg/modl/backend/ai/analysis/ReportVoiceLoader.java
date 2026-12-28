package gg.modl.backend.ai.analysis;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.ticket.data.TicketMedia;
import gg.modl.backend.ticket.repository.TicketMediaRepository;
import gg.modl.backend.transcription.transcript.ClipTranscription;
import gg.modl.backend.transcription.transcript.ClipTranscripts;
import gg.modl.backend.voice.service.VoiceClipSnapshot;
import gg.modl.backend.voice.service.VoicePlayerNames;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReportVoiceLoader {
    private final TicketMediaRepository ticketMedia;
    private final ClipTranscripts transcripts;
    private final VoicePlayerNames names;
    private final UnitOfWork unitOfWork;

    public ReportVoice load(String ticketId) {
        List<String> clipIds = unitOfWork.read(() -> ticketMedia.listByTicket(ticketId).stream()
            .filter(media -> media.kind() == MediaKind.VOICE)
            .map(TicketMedia::mediaId)
            .distinct()
            .toList());
        if (clipIds.isEmpty()) {
            return ReportVoice.NONE;
        }
        Set<String> uuids = new LinkedHashSet<>();
        List<ReportVoice.Clip> found = new ArrayList<>();
        for (VoiceClipSnapshot<ClipTranscription> snapshot : transcripts.require(clipIds)) {
            snapshot.speakers().forEach(speaker -> uuids.add(speaker.speakerUuid()));
            found.add(new ReportVoice.Clip(snapshot.clip(), snapshot.speakers(), snapshot.attachment()));
        }
        return found.isEmpty() ? ReportVoice.NONE : new ReportVoice(found, names.namesOf(uuids));
    }
}
