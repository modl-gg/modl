package gg.modl.minecraft.core.chat.live;

import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.proto.modl.v1.LiveSettingsSummary;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.function.Supplier;

public final class ChatScreeningNotice {
    private final Platform platform;
    private final LocaleManager locale;
    private final Supplier<@Nullable LiveSettingsSummary> live;

    public ChatScreeningNotice(Platform platform, LocaleManager locale, Supplier<@Nullable LiveSettingsSummary> live) {
        this.platform = platform;
        this.locale = locale;
        this.live = live;
    }

    public void greet(UUID player) {
        LiveSettingsSummary current = live.get();
        if (current == null || !current.getScreeningNotice()) return;
        platform.sendMessage(player, locale.text("live.screening_notice"));
    }
}
