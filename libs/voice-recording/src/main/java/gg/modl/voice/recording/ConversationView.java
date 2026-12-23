package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.TimeSpan;

import java.util.ArrayList;
import java.util.List;

final class ConversationView {
    private ConversationView() {
    }

    static ViewSelection select(CapturedSpeaker target, List<CapturedSpeaker> others, long fromMs, long toMs, int maxContextSpeakers) {
        List<TimeSpan> targetSpeech = Intervals.intersect(target.speech(), ReporterView.window(fromMs, toMs));
        if (targetSpeech.isEmpty()) return ViewSelection.refused(VoiceCapture.Refusal.NOT_BUFFERED);
        List<SelectedTrack> tracks = new ArrayList<>();
        tracks.add(new SelectedTrack(target, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, targetSpeech));
        List<SelectedTrack> context = new ArrayList<>();
        for (CapturedSpeaker other : others) {
            List<TimeSpan> together = Intervals.union(other.heardBy(target.uuid(), fromMs, toMs), target.heardBy(other.uuid(), fromMs, toMs));
            List<TimeSpan> heard = Intervals.intersect(other.speech(), together);
            if (!heard.isEmpty()) context.add(new SelectedTrack(other, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, heard));
        }
        tracks.addAll(ContextTracks.mostSpoken(context, maxContextSpeakers));
        return ViewSelection.of(tracks);
    }

    static ViewSelection targetOnly(CapturedSpeaker target, long fromMs, long toMs) {
        List<TimeSpan> targetSpeech = Intervals.intersect(target.speech(), ReporterView.window(fromMs, toMs));
        if (targetSpeech.isEmpty()) return ViewSelection.refused(VoiceCapture.Refusal.NOT_BUFFERED);
        List<SelectedTrack> tracks = new ArrayList<>();
        tracks.add(new SelectedTrack(target, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, targetSpeech));
        return ViewSelection.of(tracks);
    }
}
