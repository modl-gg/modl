package gg.modl.minecraft.core;

import java.util.Collections;
import java.util.UUID;

public interface PlatformMessaging {
    static String blankLines(int lines) {
        return String.join("", Collections.nCopies(Math.max(0, lines), "\n"));
    }

    void broadcast(String string);
    void clearChat(int lines);
    void staffBroadcast(String string);
    void staffBroadcast(String string, StaffAudience audience);
    void staffJsonBroadcast(String jsonMessage);
    void staffJsonBroadcast(String jsonMessage, StaffAudience audience);
    void sendMessage(UUID uuid, String message);
    void sendJsonMessage(UUID uuid, String jsonMessage);
    void setStaffAudience(StaffAudience staffAudience);
}
