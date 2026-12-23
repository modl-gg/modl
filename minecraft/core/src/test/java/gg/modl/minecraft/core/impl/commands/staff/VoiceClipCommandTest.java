package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.command.RequiresPermission;
import gg.modl.minecraft.core.command.RequiresPlayerView;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.util.Permissions;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import org.junit.jupiter.api.Test;
import revxrsal.commands.annotation.Subcommand;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceClipCommandTest {
    @Test
    void everyBufferStateHasAMessageInTheLocale() {
        LocaleManager locale = new LocaleManager();
        List<String> missing = new ArrayList<>();
        locale.setMissingKeyReporter(missing::add);
        for (VoiceBufferState state : VoiceBufferState.values()) {
            locale.text("voiceclip.state." + VoiceClipCommand.stateKey(state));
        }
        assertTrue(missing.isEmpty(), missing.toString());
    }

    @Test
    void everySubcommandNeedsThePlayerViewRuleAndTheCapturePermission() {
        assertTrue(VoiceClipCommand.class.isAnnotationPresent(RequiresPlayerView.class));
        int subcommands = 0;
        for (Method method : VoiceClipCommand.class.getDeclaredMethods()) {
            if (!method.isAnnotationPresent(Subcommand.class)) continue;
            subcommands++;
            RequiresPermission permission = method.getAnnotation(RequiresPermission.class);
            assertNotNull(permission, method.getName());
            assertEquals(Permissions.VOICE_CAPTURE, permission.value(), method.getName());
        }
        assertEquals(3, subcommands);
    }

    @Test
    void onlyCapturedClipsAreKeptOnceEach() {
        CompletableFuture<VoiceClipOutcome> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("upload failed"));
        List<CompletableFuture<VoiceClipOutcome>> outcomes = Arrays.asList(
                CompletableFuture.completedFuture(VoiceClipOutcome.captured("clip-1")),
                CompletableFuture.completedFuture(VoiceClipOutcome.captured("clip-1")),
                CompletableFuture.completedFuture(VoiceClipOutcome.refused(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_EXEMPT)),
                failed);

        assertEquals(Collections.singletonList("clip-1"), VoiceClipCommand.capturedClips(outcomes));
    }
}
