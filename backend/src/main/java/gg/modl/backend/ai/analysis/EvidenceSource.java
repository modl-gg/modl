package gg.modl.backend.ai.analysis;

import java.util.Locale;

public enum EvidenceSource {
    CHAT, VOICE;

    public String promptName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
