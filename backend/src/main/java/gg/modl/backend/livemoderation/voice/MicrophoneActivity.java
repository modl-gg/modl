package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.database.jooq.Tables.VOICE_LOGS;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.text.StorableText;
import gg.modl.backend.database.text.TextLimits;
import gg.modl.backend.infrastructure.util.UuidUtils;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.livemoderation.LiveModerationFailures;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.livemoderation.voice.VoiceLogs.DisruptiveMicrophone;
import gg.modl.backend.voice.service.PlayerPlacements;
import gg.modl.backend.voice.service.VoiceExemptionService;
import gg.modl.backend.voice.service.VoicePlayerNames;
import gg.modl.proto.modl.v1.VoiceLogEntry;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MicrophoneActivity {
    private final LiveModerationSettingsStore settings;
    private final PlayerPlacements placements;
    private final VoiceExemptionService exemptions;
    private final VoicePlayerNames names;
    private final VoiceLogs logs;
    private final LiveStats stats;
    private final Clock clock;

    public void record(MinecraftCredential credential, List<VoiceLogEntry> entries) {
        if (!settings.current().voiceMode().processes()) {
            throw LiveModerationFailures.voiceOff();
        }
        List<String> placed = entries.stream()
            .map(entry -> UuidUtils.normalize(entry.getUuid()))
            .distinct()
            .filter(uuid -> placed(credential, uuid))
            .toList();
        Set<String> exempt = exemptions.exemptAmong(placed);
        Map<String, String> known = names.namesOf(placed);
        Instant now = clock.instant();
        List<DisruptiveMicrophone> microphones = new ArrayList<>();
        for (VoiceLogEntry entry : entries) {
            String uuid = UuidUtils.normalize(entry.getUuid());
            String username = known.get(uuid);
            if (username == null || exempt.contains(uuid)) {
                continue;
            }
            Instant startedAt = Instant.ofEpochMilli(Math.min(entry.getStartedAt(), now.toEpochMilli()));
            microphones.add(new DisruptiveMicrophone(uuid, username, serverName(credential, entry), startedAt,
                startedAt.plusMillis(Integer.toUnsignedLong(entry.getContinuousMs()))));
        }
        logs.disruptive(microphones);
        stats.add(LiveStats.Counter.DISRUPTIVE_MICROPHONES, microphones.size());
    }

    private boolean placed(MinecraftCredential credential, String playerUuid) {
        String keyName = credential.keyName();
        return !credential.isMemberOnly() || (keyName != null && placements.placedOn(playerUuid, keyName));
    }

    private static String serverName(MinecraftCredential credential, VoiceLogEntry entry) {
        String name = credential.serverName(entry.getServer());
        return name == null ? "" : CappedText.of(StorableText.strip(name), TextLimits.limit(VOICE_LOGS.SERVER_NAME));
    }
}
