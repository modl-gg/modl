package gg.modl.minecraft.api.http;

import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Getter @NoArgsConstructor
public class ChatLogEntry {
    private String uuid;
    private @Nullable String username;
    private String message, server;
    private long timestamp;
    private boolean blocked;
    private List<String> ruleHits = Collections.emptyList();

    public ChatLogEntry(String uuid, @Nullable String username, String message, String server, long timestamp) {
        this(uuid, username, message, server, timestamp, false, Collections.<String>emptyList());
    }

    public ChatLogEntry(String uuid, @Nullable String username, String message, String server, long timestamp, boolean blocked,
                        List<String> ruleHits) {
        this.uuid = uuid;
        this.username = username;
        this.message = message;
        this.server = server;
        this.timestamp = timestamp;
        this.blocked = blocked;
        this.ruleHits = Collections.unmodifiableList(new ArrayList<>(ruleHits));
    }
}
