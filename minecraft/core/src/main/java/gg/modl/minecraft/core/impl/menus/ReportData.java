package gg.modl.minecraft.core.impl.menus;

import gg.modl.minecraft.core.service.ReportChatLog;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

@Getter @Setter
public class ReportData {
    private String reason;
    private @Nullable ReportChatLog chatLog;
    private @Nullable String details;
    private boolean chatReport;
    private boolean replayCapture;
    private boolean attachReplay;
    private boolean voiceCapture;
    private boolean attachVoice;

    public ReportData(String reason, boolean chatReport) {
        this.reason = reason;
        this.chatReport = chatReport;
    }

    public boolean hasEvidenceStep() {
        return chatReport || replayCapture;
    }
}
