package gg.modl.backend.webhook;

import gg.modl.backend.instance.InstanceContext;
import gg.modl.backend.instance.PublicUrls;
import gg.modl.backend.settings.service.GeneralSettingsService;
import gg.modl.backend.webhook.settings.WebhookSettings;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WebhookAvatars {
    private final GeneralSettingsService generalSettingsService;
    private final InstanceContext instanceContext;
    private final PublicUrls publicUrls;

    Optional<String> of(WebhookSettings settings) {
        String chosen = WebhookAvatarUrls.ownerChosen(settings.getAvatarUrl());
        String avatar = chosen.isEmpty() ? currentPanelIcon() : chosen;
        return WebhookAvatarUrls.resolve(avatar, publicUrls.origin());
    }

    private String currentPanelIcon() {
        return generalSettingsService.getGeneralSettings(instanceContext.instance()).getPanelIconUrl();
    }
}
