package gg.modl.minecraft.core.menu.report;

import gg.modl.minecraft.core.chat.ReportChatLog;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

@Getter @Setter
public class ReportData {
    private String reason;
    private @Nullable ReportChatLog chatLog;
    private @Nullable String details;
    private boolean chatReport;
    private CompletableFuture<Boolean> replayOffer = CompletableFuture.completedFuture(false);
    private boolean attachReplay;
    private CompletableFuture<Boolean> voiceOffer = CompletableFuture.completedFuture(false);
    private boolean attachVoice;

    public ReportData(String reason, boolean chatReport) {
        this.reason = reason;
        this.chatReport = chatReport;
    }

    public boolean isReplayCapture() {
        return Boolean.TRUE.equals(replayOffer.getNow(false));
    }

    public boolean isVoiceCapture() {
        return Boolean.TRUE.equals(voiceOffer.getNow(false));
    }

    public boolean hasEvidenceStep() {
        return chatReport || isReplayCapture();
    }
}
