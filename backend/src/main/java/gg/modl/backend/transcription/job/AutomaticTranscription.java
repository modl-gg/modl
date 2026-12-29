package gg.modl.backend.transcription.job;

import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.ai.settings.ReportTranscriptionMode;
import gg.modl.backend.instance.InstanceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AutomaticTranscription {
    private final AIModerationSettingsService moderationSettings;
    private final InstanceContext instanceContext;

    public boolean allows(TranscriptionRequester requester) {
        return !requester.automatic()
            || moderationSettings.getAIModerationSettings(instanceContext.instance()).getReportTranscription() != ReportTranscriptionMode.OFF;
    }
}
