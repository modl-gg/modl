package gg.modl.minecraft.bungee;

import dev.simplix.cirrus.text.LegacyColorCodes;
import net.md_5.bungee.api.chat.TextComponent;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Colors {
    private Colors() {
    }

    private static final Map<String, Character> CODES = new HashMap<>();

    static {
        CODES.put("black", '0');
        CODES.put("dark_blue", '1');
        CODES.put("dark_green", '2');
        CODES.put("dark_aqua", '3');
        CODES.put("dark_red", '4');
        CODES.put("dark_purple", '5');
        CODES.put("gold", '6');
        CODES.put("gray", '7');
        CODES.put("grey", '7');
        CODES.put("dark_gray", '8');
        CODES.put("dark_grey", '8');
        CODES.put("blue", '9');
        CODES.put("green", 'a');
        CODES.put("aqua", 'b');
        CODES.put("red", 'c');
        CODES.put("light_purple", 'd');
        CODES.put("yellow", 'e');
        CODES.put("white", 'f');

        CODES.put("u", 'n');
        CODES.put("underlined", 'n');
        CODES.put("st", 'm');
        CODES.put("strikethrough", 'm');
        CODES.put("obf", 'k');
        CODES.put("obfuscated", 'k');
        CODES.put("i", 'o');
        CODES.put("italic", 'o');
        CODES.put("em", 'o');
        CODES.put("b", 'l');
        CODES.put("bold", 'l');
        CODES.put("r", 'r');
        CODES.put("reset", 'r');
    }

    private static final Pattern TAG =
            Pattern.compile("<(/?)(?:#([0-9a-fA-F]{6})|([a-z_]+))>", Pattern.CASE_INSENSITIVE);

    @SuppressWarnings("all")
    public static String convert(String miniMessage) {
        Matcher matcher = TAG.matcher(miniMessage);
        StringBuffer out = new StringBuffer();

        while (matcher.find()) {
            String replacement = null;
            boolean closing = !matcher.group(1).isEmpty();

            if (matcher.group(2) != null) {
                replacement = closing ? "" : toLegacyHex(matcher.group(2));
            } else {
                Character code = CODES.get(matcher.group(3).toLowerCase(Locale.US));
                if (code != null) {
                    replacement = closing ? "" : String.valueOf('§') + code;
                }
            }

            if (replacement == null) {
                replacement = matcher.group();
            }

            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);

        return out.toString();
    }

    private static String toLegacyHex(String hex) {
        StringBuilder legacy = new StringBuilder(14).append('§').append('x');
        for (int i = 0; i < hex.length(); i++) {
            legacy.append('§').append(hex.charAt(i));
        }
        return legacy.toString();
    }


    static TextComponent get(String text) {
        return new TextComponent(TextComponent.fromLegacy(convert(LegacyColorCodes.translateAmpersandCodes(text))));
    }
}
