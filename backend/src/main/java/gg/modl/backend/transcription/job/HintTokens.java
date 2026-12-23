package gg.modl.backend.transcription.job;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class HintTokens {
    private static final Pattern NOT_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern COMBINING = Pattern.compile("\\p{M}+");

    private HintTokens() {
    }

    public static List<String> tokens(String text) {
        String folded = COMBINING.matcher(Normalizer.normalize(text, Normalizer.Form.NFKD)).replaceAll("").toLowerCase(Locale.ROOT);
        List<String> tokens = new ArrayList<>();
        for (String token : NOT_WORD.split(folded)) {
            if (!token.isEmpty()) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    public static String normalized(String text) {
        return String.join(" ", tokens(text));
    }

    public static Set<String> of(Collection<String> hints) {
        Set<String> tokens = new LinkedHashSet<>();
        hints.forEach(hint -> tokens.addAll(tokens(hint)));
        return Set.copyOf(tokens);
    }

    public static double share(String text, Set<String> hintTokens) {
        List<String> tokens = tokens(text);
        if (tokens.isEmpty() || hintTokens.isEmpty()) {
            return 0;
        }
        long hinted = tokens.stream().filter(hintTokens::contains).count();
        return (double) hinted / tokens.size();
    }
}
