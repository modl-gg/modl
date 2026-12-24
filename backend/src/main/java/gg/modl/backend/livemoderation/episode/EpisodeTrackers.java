package gg.modl.backend.livemoderation.episode;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class EpisodeTrackers {
    public static final String CHAT = "chatEpisodeTracker";
    public static final String VOICE = "voiceEpisodeTracker";

    @Bean(CHAT)
    EpisodeTracker chatEpisodeTracker() {
        return new EpisodeTracker();
    }

    @Bean(VOICE)
    EpisodeTracker voiceEpisodeTracker() {
        return new EpisodeTracker();
    }
}
