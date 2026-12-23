package gg.modl.voice.format;

import gg.modl.proto.modl.v1.MutedAttempt;
import gg.modl.proto.modl.v1.VoiceAudience;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceClipManifest;
import gg.modl.proto.modl.v1.VoicePlugin;
import gg.modl.proto.modl.v1.VoicePluginKind;
import gg.modl.proto.modl.v1.VoiceSpan;
import gg.modl.proto.modl.v1.VoiceTrack;
import gg.modl.proto.modl.v1.VoiceTrackRole;

final class ManifestCheck {
    private static final int MAX_SERVER_NAME = 64;
    private static final int MAX_MC_VERSION = 32;
    private static final int MAX_PLUGIN_VERSION = 32;

    private ManifestCheck() {
    }

    static void check(VoiceClipManifest manifest) throws VoiceFormatException {
        if (manifest.getFormatVersion() != VoiceClipFormat.FORMAT_VERSION) throw invalid("format version " + manifest.getFormatVersion());
        if (manifest.getSampleRate() != VoiceClipFormat.SAMPLE_RATE) throw new VoiceFormatException(VoiceRefusal.UNSUPPORTED_SAMPLE_RATE);
        if (manifest.getDurationMs() > VoiceLimits.MAX_DURATION_MS) throw new VoiceFormatException(VoiceRefusal.DURATION_TOO_LONG);
        if (manifest.getDurationMs() < 1) throw invalid("no duration");
        if (manifest.getClipStartedAtMs() < 0) throw invalid("clip start");
        if (!SpeakerIds.uuid(manifest.getTargetUuid())) throw invalid("target uuid");
        if (manifest.getServerName().length() > MAX_SERVER_NAME || manifest.getMcVersion().length() > MAX_MC_VERSION) throw invalid("server facts");
        if (manifest.getReason() == VoiceCaptureReason.VOICE_CAPTURE_REASON_UNSPECIFIED || manifest.getReason() == VoiceCaptureReason.UNRECOGNIZED) {
            throw invalid("reason");
        }
        checkPlugin(manifest.getVoicePlugin());
        int tracks = manifest.getTracksCount();
        if (tracks > VoiceLimits.MAX_TRACKS) throw new VoiceFormatException(VoiceRefusal.TOO_MANY_TRACKS);
        if (tracks < 1) throw invalid("no tracks");
        for (int i = 0; i < tracks; i++) checkTrack(manifest, manifest.getTracks(i), i);
        if (manifest.getAudienceCount() > VoiceLimits.MAX_AUDIENCE_SAMPLES) throw new VoiceFormatException(VoiceRefusal.TOO_MANY_AUDIENCE_SAMPLES);
        for (VoiceAudience sample : manifest.getAudienceList()) checkAudience(manifest, sample, tracks);
        if (manifest.getMutedAttemptsCount() > VoiceLimits.MAX_MUTED_ATTEMPTS) throw new VoiceFormatException(VoiceRefusal.TOO_MANY_MUTED_ATTEMPTS);
        for (MutedAttempt attempt : manifest.getMutedAttemptsList()) checkMutedAttempt(manifest, attempt, tracks);
    }

    private static void checkPlugin(VoicePlugin plugin) throws VoiceFormatException {
        VoicePluginKind kind = plugin.getKind();
        if (kind == VoicePluginKind.VOICE_PLUGIN_KIND_UNSPECIFIED || kind == VoicePluginKind.UNRECOGNIZED) throw invalid("voice plugin");
        if (plugin.getVersion().length() > MAX_PLUGIN_VERSION) throw invalid("voice plugin version");
    }

    private static void checkTrack(VoiceClipManifest manifest, VoiceTrack track, int position) throws VoiceFormatException {
        if (track.getIndex() != position) throw invalid("track " + position + " has index " + track.getIndex());
        if (!SpeakerIds.uuid(track.getSpeakerUuid())) throw invalid("speaker uuid of track " + position);
        if (!SpeakerIds.name(track.getSpeakerName())) throw new VoiceFormatException(VoiceRefusal.INVALID_SPEAKER_NAME);
        VoiceTrackRole role = track.getRole();
        if (role == VoiceTrackRole.VOICE_TRACK_ROLE_UNSPECIFIED || role == VoiceTrackRole.UNRECOGNIZED) throw invalid("role of track " + position);
        boolean target = track.getSpeakerUuid().equalsIgnoreCase(manifest.getTargetUuid());
        if ((role == VoiceTrackRole.VOICE_TRACK_ROLE_TARGET) != target) throw invalid("track " + position + " role does not match the target");
        if (position == 0 && role != VoiceTrackRole.VOICE_TRACK_ROLE_TARGET) throw invalid("the first track is not the target");
        if (track.getChannels() != 1 && track.getChannels() != 2) throw new VoiceFormatException(VoiceRefusal.UNSUPPORTED_CHANNEL_COUNT);
        long duration = manifest.getDurationMs();
        if (track.getSpeechMs() > duration || track.getFirstPacketMs() > duration || track.getLastPacketMs() > duration
                || track.getFirstPacketMs() > track.getLastPacketMs()) {
            throw invalid("timing of track " + position);
        }
        if (track.getSpansCount() > VoiceLimits.MAX_SPANS_PER_TRACK) throw new VoiceFormatException(VoiceRefusal.TOO_MANY_SPANS);
        long previousEnd = 0;
        for (VoiceSpan span : track.getSpansList()) {
            if (span.getEndMs() < span.getStartMs() || span.getEndMs() > duration || span.getStartMs() < previousEnd) {
                throw invalid("spans of track " + position);
            }
            previousEnd = span.getEndMs();
        }
    }

    private static void checkAudience(VoiceClipManifest manifest, VoiceAudience sample, int tracks) throws VoiceFormatException {
        if (sample.getSpeakerIndex() >= tracks || sample.getAtMs() > manifest.getDurationMs()
                || (sample.getListenerTracks() >>> tracks) != 0 || sample.getOutsideListeners() > VoiceLimits.MAX_LISTENERS_PER_SAMPLE) {
            throw invalid("audience sample");
        }
    }

    private static void checkMutedAttempt(VoiceClipManifest manifest, MutedAttempt attempt, int tracks) throws VoiceFormatException {
        if (attempt.getSpeakerIndex() >= tracks || (long) attempt.getStartMs() + attempt.getDurationMs() > manifest.getDurationMs()) {
            throw invalid("muted attempt");
        }
    }

    private static VoiceFormatException invalid(String detail) {
        return new VoiceFormatException(VoiceRefusal.INVALID_MANIFEST, detail);
    }
}
