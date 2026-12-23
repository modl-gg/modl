package gg.modl.minecraft.core.text;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class MarkupTemplate {
    private final List<TextRun> runs;

    private MarkupTemplate(List<TextRun> runs) {
        this.runs = Collections.unmodifiableList(runs);
    }

    public static MarkupTemplate parse(String markup) {
        return new MarkupTemplate(Markup.parse(markup));
    }

    public ChatText render(Map<String, ?> values) {
        return ChatText.of(WebLinks.link(PlaceholderValues.insert(runs, values)));
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        return other instanceof MarkupTemplate && runs.equals(((MarkupTemplate) other).runs);
    }

    @Override
    public int hashCode() {
        return runs.hashCode();
    }
}
