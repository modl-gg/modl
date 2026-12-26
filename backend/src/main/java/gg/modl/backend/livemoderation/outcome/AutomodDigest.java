package gg.modl.backend.livemoderation.outcome;

import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.webhook.DiscordMarkdown;
import gg.modl.backend.webhook.DiscordWebhookDelivery;
import gg.modl.backend.webhook.WebhookEvent;
import gg.modl.backend.webhook.WebhookPublisher;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AutomodDigest {
    static final long INTERVAL_MILLIS = 600_000;
    static final String DIGEST_TITLE = "Automod digest";
    static final String PRIORITY_TITLE = "Automod priority alert";
    static final String RAID_TITLE = "Automod raid alert";
    static final int MAX_TARGETS = 256;

    private final LiveModerationSettingsStore settings;
    private final WebhookPublisher publisher;
    private final LiveOutcomeNames names;
    private final PublicUrls urls;
    private final Map<String, Integer> episodes = new TreeMap<>();

    public AutomodDigest(LiveModerationSettingsStore settings, WebhookPublisher publisher, LiveOutcomeNames names, PublicUrls urls) {
        this.settings = settings;
        this.publisher = publisher;
        this.names = names;
        this.urls = urls;
    }

    public synchronized void episodeRecorded(String outcomeTarget) {
        if (episodes.size() < MAX_TARGETS || episodes.containsKey(outcomeTarget)) {
            episodes.merge(outcomeTarget, 1, Integer::sum);
        }
    }

    public void priorityAlert(LiveAlertKind kind, String player, String server, @Nullable String ticketId) {
        if (enabled()) {
            String line = names.nameOf(kind.outcomeTarget()) + ": " + DiscordMarkdown.escape(player) + " on " + DiscordMarkdown.escape(server);
            send(PRIORITY_TITLE, ticketId == null ? line : line + "\n" + urls.staffTicket(ticketId));
        }
    }

    public void raid(String server, int players) {
        if (enabled()) {
            send(RAID_TITLE, players + " players on " + DiscordMarkdown.escape(server));
        }
    }

    @Scheduled(fixedDelay = INTERVAL_MILLIS, initialDelay = INTERVAL_MILLIS)
    public void flush() {
        Map<String, Integer> counted = drain();
        if (counted.isEmpty() || !enabled()) {
            return;
        }
        int total = counted.values().stream().mapToInt(Integer::intValue).sum();
        String lines = counted.entrySet().stream()
            .map(entry -> names.nameOf(entry.getKey()) + ": " + entry.getValue())
            .collect(Collectors.joining("\n"));
        send(DIGEST_TITLE, total + (total == 1 ? " new episode" : " new episodes") + " in the last 10 minutes\n" + lines);
    }

    private synchronized Map<String, Integer> drain() {
        Map<String, Integer> counted = Map.copyOf(episodes);
        episodes.clear();
        return new TreeMap<>(counted);
    }

    private boolean enabled() {
        return settings.current().outcomes().automodWebhook();
    }

    private void send(String title, String description) {
        publisher.publish(WebhookEvent.AUTOMOD, Map.of(DiscordWebhookDelivery.AUTOMOD_TITLE, title,
            DiscordWebhookDelivery.AUTOMOD_DESCRIPTION, description));
    }
}
