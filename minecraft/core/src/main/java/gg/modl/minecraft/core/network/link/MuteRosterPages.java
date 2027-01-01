package gg.modl.minecraft.core.network.link;

import gg.modl.proto.modl.v1.ChatMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;

import java.util.ArrayList;
import java.util.List;

final class MuteRosterPages {
    static final int PAGE_SIZE = 512;
    static final int MAX_PAGES = 16;
    static final int MAX_MUTED_COMMANDS = 256;
    static final int MAX_COMMAND_LENGTH = 64;
    static final int CHAT_MUTE_PAGE_BYTES = 48 * 1024;

    private final List<VoiceMuteRosterEvent.Builder> pages = new ArrayList<>();
    private boolean complete = true;

    MuteRosterPages() {
        pages.add(VoiceMuteRosterEvent.newBuilder());
    }

    List<VoiceMuteRosterEvent.Builder> pages() {
        return pages;
    }

    boolean isComplete() {
        return complete;
    }

    boolean addMutedCommands(List<String> commands) {
        boolean allSent = true;
        for (String command : commands) {
            if (command.isEmpty()) continue;
            if (command.length() > MAX_COMMAND_LENGTH || current().getMutedCommandsCount() == MAX_MUTED_COMMANDS) {
                allSent = false;
            } else {
                current().addMutedCommands(command);
            }
        }
        return allSent;
    }

    void addVoiceMutes(List<VoiceMuteEntry> mutes) {
        for (VoiceMuteEntry mute : mutes) {
            if (current().getEntriesCount() == PAGE_SIZE && !startPage()) return;
            current().addEntries(mute);
        }
    }

    void addChatMutes(List<ChatMuteEntry> mutes) {
        int bytes = current().build().getSerializedSize();
        for (ChatMuteEntry mute : mutes) {
            int size = VoiceMuteRosterEvent.newBuilder().addChatEntries(mute).build().getSerializedSize();
            if (bytes + size > CHAT_MUTE_PAGE_BYTES || current().getChatEntriesCount() == PAGE_SIZE) {
                if (!startPage()) return;
                bytes = 0;
            }
            current().addChatEntries(mute);
            bytes += size;
        }
    }

    private VoiceMuteRosterEvent.Builder current() {
        return pages.get(pages.size() - 1);
    }

    private boolean startPage() {
        if (pages.size() == MAX_PAGES) {
            complete = false;
            return false;
        }
        pages.add(VoiceMuteRosterEvent.newBuilder());
        return true;
    }
}
