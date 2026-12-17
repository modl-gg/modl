package gg.modl.minecraft.core.login;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.util.PluginLogger;

import java.util.regex.Pattern;

public final class LoginRefusalLog {
    private static final Pattern LINE_BREAK = Pattern.compile("\\R");

    private LoginRefusalLog() {
    }

    public static void refused(PluginLogger logger, String player, ChatText refusal) {
        logger.debug("Login blocked for " + player + ": " + summary(refusal));
    }

    static String summary(ChatText refusal) {
        String plain = refusal.plainText().trim();
        return LINE_BREAK.split(plain, 2)[0].trim();
    }
}
