package gg.modl.minecraft.core.command.error;

import gg.modl.minecraft.core.command.ChatTextActor;
import gg.modl.minecraft.core.locale.LocaleManager;
import lombok.RequiredArgsConstructor;
import revxrsal.commands.command.CommandActor;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

@RequiredArgsConstructor
public final class CommandErrorReplies {
    static final int MAX_VALUE_LENGTH = 256;

    private static final String ELLIPSIS = "...";

    private final LocaleManager localeManager;

    public void send(CommandActor actor, CommandError error) {
        Map<String, String> shown = new HashMap<>();
        error.getValues().forEach((name, value) -> shown.put(name, abbreviate(value)));
        ChatTextActor.reply(actor, localeManager.textWithPlayerText(error.getLocaleKey(), Collections.<String, String>emptyMap(), shown));
    }

    private static String abbreviate(String value) {
        if (value.length() <= MAX_VALUE_LENGTH) return value;
        int end = MAX_VALUE_LENGTH - ELLIPSIS.length();
        if (Character.isHighSurrogate(value.charAt(end - 1))) end--;
        return value.substring(0, end) + ELLIPSIS;
    }
}
