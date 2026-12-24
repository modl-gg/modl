package gg.modl.minecraft.core.chat.live;

import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.session.OncePerSessionNotice;
import gg.modl.proto.modl.v1.LiveSettingsSummary;

import java.util.UUID;

public final class ChatScreeningNotice {
    private final OncePerSessionNotice notice;

    public ChatScreeningNotice(Platform platform, LocaleManager locale) {
        this.notice = new OncePerSessionNotice(platform::runForPlayer,
                player -> platform.sendMessage(player, locale.text("live.screening_notice")));
    }

    public void apply(LiveSettingsSummary live) {
        notice.setActive(live.getScreeningNotice());
    }

    public void joined(UUID player) {
        notice.sessionEnded(player);
        notice.arrived(player);
    }

    public void left(UUID player) {
        notice.sessionEnded(player);
    }
}
