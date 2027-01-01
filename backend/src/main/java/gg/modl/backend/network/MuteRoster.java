package gg.modl.backend.network;

import gg.modl.proto.modl.v1.ChatMuteEntry;
import java.util.Map;
import java.util.SortedSet;

record MuteRoster(Map<String, Long> voice, Map<String, ChatMuteEntry> chat, SortedSet<String> mutedCommands) {
    boolean isEmpty() {
        return voice.isEmpty() && chat.isEmpty() && mutedCommands.isEmpty();
    }
}
