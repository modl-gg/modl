package gg.modl.voice.recording;

import gg.modl.proto.modl.v1.VoiceTrackRole;
import gg.modl.voice.format.TimeSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class ReporterView {
    private ReporterView() {
    }

    static ViewSelection select(CapturedSpeaker target, CapturedSpeaker reporter, List<CapturedSpeaker> others, long fromMs, long toMs,
                                int maxContextSpeakers) {
        List<TimeSpan> heardTarget = Intervals.intersect(target.speech(), target.heardBy(reporter.uuid(), fromMs, toMs));
        if (heardTarget.isEmpty()) return ViewSelection.refused(target.speech().isEmpty() ? VoiceCapture.Refusal.NOT_BUFFERED : VoiceCapture.Refusal.NOT_HEARD);
        List<SelectedTrack> tracks = new ArrayList<>();
        tracks.add(new SelectedTrack(target, VoiceTrackRole.VOICE_TRACK_ROLE_TARGET, heardTarget));
        List<TimeSpan> ownSpeech = Intervals.intersect(reporter.speech(), window(fromMs, toMs));
        if (!ownSpeech.isEmpty()) tracks.add(new SelectedTrack(reporter, VoiceTrackRole.VOICE_TRACK_ROLE_REPORTER, ownSpeech));
        List<SelectedTrack> context = new ArrayList<>();
        UUID listener = reporter.uuid();
        for (CapturedSpeaker other : others) {
            List<TimeSpan> heard = Intervals.intersect(other.speech(), other.heardBy(listener, fromMs, toMs));
            if (!heard.isEmpty()) context.add(new SelectedTrack(other, VoiceTrackRole.VOICE_TRACK_ROLE_CONTEXT, heard));
        }
        tracks.addAll(ContextTracks.mostSpoken(context, maxContextSpeakers));
        return ViewSelection.of(tracks);
    }

    static List<TimeSpan> window(long fromMs, long toMs) {
        List<TimeSpan> window = new ArrayList<>(1);
        window.add(new TimeSpan(fromMs, toMs));
        return window;
    }
}
