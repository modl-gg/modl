package gg.modl.minecraft.modded.adapter.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.advancements.DisplayInfo;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class AdvancementAnnouncementMixinTest {
    @Test
    void theHookModifiesTheChatAnnouncementSwitchOfThisMinecraftVersion() throws NoSuchMethodException {
        List<String> targets = Arrays.stream(AdvancementAnnouncementMixin.class.getDeclaredMethods())
                .map(hook -> hook.getAnnotation(ModifyReturnValue.class))
                .filter(Objects::nonNull)
                .flatMap(modify -> Arrays.stream(modify.method()))
                .toList();

        assertFalse(targets.isEmpty());
        for (String target : targets) {
            assertEquals(boolean.class, DisplayInfo.class.getMethod(target).getReturnType(), target);
        }
    }
}
