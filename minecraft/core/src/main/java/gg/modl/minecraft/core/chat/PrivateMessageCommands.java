package gg.modl.minecraft.core.chat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class PrivateMessageCommands {
    public static final int MIN_TEXT_WORD = 1;
    public static final int MAX_TEXT_WORD = 3;
    public static final PrivateMessageCommands NONE = new PrivateMessageCommands(Collections.<Integer, List<String>>emptyMap());

    private final Map<Integer, List<String>> commandsByTextWord;

    private PrivateMessageCommands(Map<Integer, List<String>> commandsByTextWord) {
        this.commandsByTextWord = commandsByTextWord;
    }

    public static PrivateMessageCommands of(Map<String, Integer> textWordByCommand) {
        Map<Integer, List<String>> grouped = new TreeMap<>();
        for (Map.Entry<String, Integer> entry : textWordByCommand.entrySet()) {
            int textWord = entry.getValue();
            if (!acceptsTextWord(textWord)) {
                throw new IllegalArgumentException("The message text of " + entry.getKey() + " must start at word "
                        + MIN_TEXT_WORD + " to " + MAX_TEXT_WORD);
            }
            List<String> commands = grouped.get(textWord);
            if (commands == null) {
                commands = new ArrayList<>();
                grouped.put(textWord, commands);
            }
            commands.add(entry.getKey());
        }
        Map<Integer, List<String>> frozen = new TreeMap<>();
        for (Map.Entry<Integer, List<String>> group : grouped.entrySet()) {
            frozen.put(group.getKey(), Collections.unmodifiableList(group.getValue()));
        }
        return new PrivateMessageCommands(Collections.unmodifiableMap(frozen));
    }

    public static boolean acceptsTextWord(int textWord) {
        return textWord >= MIN_TEXT_WORD && textWord <= MAX_TEXT_WORD;
    }

    public Map<Integer, List<String>> commandsByTextWord() {
        return commandsByTextWord;
    }
}
