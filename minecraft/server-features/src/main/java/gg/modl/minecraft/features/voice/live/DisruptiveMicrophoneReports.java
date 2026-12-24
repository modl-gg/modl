package gg.modl.minecraft.features.voice.live;

import gg.modl.minecraft.api.http.VoiceApi;
import gg.modl.minecraft.api.http.request.DisruptiveMicrophone;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.voice.recording.DisruptiveEpisode;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class DisruptiveMicrophoneReports {
    static final int MAX_BATCH = 500;

    private final Supplier<@Nullable VoiceApi> backend;
    private final Supplier<String> serverName;
    private final PluginLogger logger;

    public DisruptiveMicrophoneReports(Supplier<@Nullable VoiceApi> backend, Supplier<String> serverName, PluginLogger logger) {
        this.backend = backend;
        this.serverName = serverName;
        this.logger = logger;
    }

    void send(List<DisruptiveEpisode> episodes) {
        if (episodes.isEmpty()) return;
        String server = serverName.get();
        List<DisruptiveMicrophone> microphones = new ArrayList<>(episodes.size());
        for (DisruptiveEpisode episode : episodes) {
            microphones.add(new DisruptiveMicrophone(episode.getSpeaker(), server, episode.getStartedAtMs(),
                    episode.getContinuousMs(), episode.getBytesPerSecond()));
        }
        for (int from = 0; from < microphones.size(); from += MAX_BATCH) {
            report(new ArrayList<>(microphones.subList(from, Math.min(microphones.size(), from + MAX_BATCH))));
        }
    }

    private void report(List<DisruptiveMicrophone> batch) {
        try {
            VoiceApi api = backend.get();
            if (api == null) return;
            Futures.whenComplete(api.reportDisruptiveMicrophones(batch), (sent, failure) -> {
                if (failure != null) logger.debug("[live] Could not report microphone activity: " + failure.getMessage());
            }, logger);
        } catch (RuntimeException unavailable) {
            logger.debug("[live] Could not report microphone activity: " + unavailable.getMessage());
        }
    }
}
