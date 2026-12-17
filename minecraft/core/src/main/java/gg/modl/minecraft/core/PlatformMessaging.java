package gg.modl.minecraft.core;

import gg.modl.minecraft.core.text.ChatText;

import java.util.Collections;
import java.util.UUID;

public interface PlatformMessaging {
    static String blankLines(int lines) {
        return String.join("", Collections.nCopies(Math.max(0, lines), "\n"));
    }

    void broadcast(String string);
    void clearChat(int lines);
    void staffBroadcast(String string);
    void staffBroadcast(ChatText text, StaffAudience audience);
    void sendMessage(UUID uuid, ChatText message);
    void setStaffAudience(StaffAudience staffAudience);

    default void staffBroadcast(String string, StaffAudience audience) {
        staffBroadcast(ChatText.fromLegacy(string), audience);
    }

    default void sendMessage(UUID uuid, String message) {
        sendMessage(uuid, ChatText.fromLegacy(message));
    }
}
