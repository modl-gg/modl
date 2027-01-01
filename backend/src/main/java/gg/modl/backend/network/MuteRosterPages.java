package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ChatMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class MuteRosterPages {
    private final List<VoiceMuteRosterEvent.Builder> pages = new ArrayList<>();

    private MuteRosterPages() {
        pages.add(VoiceMuteRosterEvent.newBuilder());
    }

    static List<VoiceMuteRosterEvent.Builder> of(MuteRoster roster) {
        MuteRosterPages pages = new MuteRosterPages();
        pages.current().addAllMutedCommands(roster.mutedCommands().stream().limit(NetworkLimits.MUTED_COMMANDS).toList());
        pages.addVoice(roster.voice());
        pages.addChat(roster.chat());
        return pages.pages;
    }

    private void addVoice(Map<String, Long> voice) {
        for (Map.Entry<String, Long> muted : voice.entrySet()) {
            if (current().getEntriesCount() == NetworkLimits.VOICE_ROSTER_PAGE_SIZE && !startPage()) {
                return;
            }
            VoiceMuteEntry.Builder entry = VoiceMuteEntry.newBuilder().setMinecraftUuid(muted.getKey());
            if (muted.getValue() != VoiceMuteRosterCache.PERMANENT) {
                entry.setUntilMs(muted.getValue());
            }
            current().addEntries(entry);
        }
    }

    private void addChat(Map<String, ChatMuteEntry> chat) {
        int bytes = current().build().getSerializedSize();
        for (ChatMuteEntry entry : chat.values()) {
            int size = VoiceMuteRosterEvent.newBuilder().addChatEntries(entry).build().getSerializedSize();
            boolean full = bytes + size > NetworkLimits.CHAT_MUTE_PAGE_BYTES
                || current().getChatEntriesCount() == NetworkLimits.VOICE_ROSTER_PAGE_SIZE;
            if (full) {
                if (!startPage()) {
                    return;
                }
                bytes = 0;
            }
            current().addChatEntries(entry);
            bytes += size;
        }
    }

    private VoiceMuteRosterEvent.Builder current() {
        return pages.getLast();
    }

    private boolean startPage() {
        return pages.size() < NetworkLimits.VOICE_ROSTER_MAX_PAGES && pages.add(VoiceMuteRosterEvent.newBuilder());
    }
}
