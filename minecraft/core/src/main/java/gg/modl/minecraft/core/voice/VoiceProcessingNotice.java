package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.session.OncePerSessionNotice;

import java.util.UUID;

public final class VoiceProcessingNotice implements VoiceSessions {
    private final OncePerSessionNotice notice;

    public VoiceProcessingNotice(VoicePlayers players, VoiceTexts texts) {
        this.notice = new OncePerSessionNotice(players::runForPlayer,
                player -> players.sendMessage(player, texts.processingNotice()));
    }

    public boolean admitted(UUID player) {
        return notice.noticed(player);
    }

    public boolean active() {
        return notice.active();
    }

    public void setActive(boolean processing) {
        notice.setActive(processing);
    }

    @Override
    public void connected(UUID player) {
        notice.arrived(player);
    }

    @Override
    public void disconnected(UUID player) {
        notice.departed(player);
    }

    public void playerLeft(UUID player) {
        notice.sessionEnded(player);
    }
}
