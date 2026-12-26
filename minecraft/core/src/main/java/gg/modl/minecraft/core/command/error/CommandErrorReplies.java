package gg.modl.minecraft.core.command.error;

import gg.modl.minecraft.api.TextCut;
import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.locale.LocaleManager;
import lombok.RequiredArgsConstructor;
import revxrsal.commands.command.CommandActor;

import java.util.HashMap;
import java.util.Map;

@RequiredArgsConstructor
public final class CommandErrorReplies {
    static final int MAX_VALUE_LENGTH = 256;

    private final LocaleManager localeManager;

    public void send(CommandActor actor, CommandError error) {
        Map<String, Object> shown = new HashMap<>();
        error.getValues().forEach((name, value) -> shown.put(name, value instanceof String ? TextCut.cutWithEllipsis((String) value, MAX_VALUE_LENGTH) : value));
        ChatTextActor.reply(actor, localeManager.text(error.getLocaleKey(), shown));
    }
}
