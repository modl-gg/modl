package gg.modl.minecraft.features.voice;

import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.mute.ChatMuteRoster;
import gg.modl.minecraft.core.network.PageCollector;
import gg.modl.minecraft.core.network.link.ChatMuteProtos;
import gg.modl.minecraft.core.util.Uuids;
import gg.modl.minecraft.core.voice.MemberVoiceSink;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.modl.v1.ChatMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class VoiceMuteRosterReconciler implements MemberVoiceSink {
    private final VoiceMuteRoster voiceMutes;
    private final ChatMuteRoster chatMutes;
    private final PageCollector<VoiceMuteRosterEvent> pages = new PageCollector<>();
    private @Nullable String appliedEpoch;
    private long appliedRevision;

    public VoiceMuteRosterReconciler(VoiceMuteRoster voiceMutes, ChatMuteRoster chatMutes) {
        this.voiceMutes = voiceMutes;
        this.chatMutes = chatMutes;
    }

    @Override
    public synchronized void roster(VoiceMuteRosterEvent event) {
        if (alreadyApplied(event)) return;
        pages.accept(event.getEpoch(), event.getRevision(), event.getPage(), event.getPageCount(), event)
                .ifPresent(complete -> {
                    appliedEpoch = event.getEpoch();
                    appliedRevision = event.getRevision();
                    voiceMutes.replaceAll(voiceMutesIn(complete));
                    chatMutes.replaceAll(chatMutesIn(complete), mutedCommandsIn(complete));
                });
    }

    private boolean alreadyApplied(VoiceMuteRosterEvent event) {
        return event.getEpoch().equals(appliedEpoch) && Long.compareUnsigned(event.getRevision(), appliedRevision) <= 0;
    }

    private static Map<UUID, Long> voiceMutesIn(List<VoiceMuteRosterEvent> pages) {
        Map<UUID, Long> mutes = new HashMap<>();
        for (VoiceMuteRosterEvent page : pages) {
            for (VoiceMuteEntry entry : page.getEntriesList()) {
                UUID player = Uuids.parse(entry.getMinecraftUuid());
                if (player != null) mutes.put(player, entry.hasUntilMs() ? entry.getUntilMs() : VoiceMuteRoster.PERMANENT);
            }
        }
        return mutes;
    }

    private static Map<UUID, SimplePunishment> chatMutesIn(List<VoiceMuteRosterEvent> pages) {
        Map<UUID, SimplePunishment> mutes = new HashMap<>();
        for (VoiceMuteRosterEvent page : pages) {
            for (ChatMuteEntry entry : page.getChatEntriesList()) {
                UUID player = Uuids.parse(entry.getMinecraftUuid());
                if (player != null) mutes.put(player, ChatMuteProtos.fromProto(entry));
            }
        }
        return mutes;
    }

    private static List<String> mutedCommandsIn(List<VoiceMuteRosterEvent> pages) {
        List<String> commands = new ArrayList<>();
        for (VoiceMuteRosterEvent page : pages) commands.addAll(page.getMutedCommandsList());
        return commands;
    }
}
