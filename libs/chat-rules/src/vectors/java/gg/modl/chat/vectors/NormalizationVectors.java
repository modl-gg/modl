package gg.modl.chat.vectors;

import gg.modl.chat.rules.ChatRuleEngine;
import gg.modl.chat.text.CodePointEscapes;
import gg.modl.chat.text.NormalizedText;
import gg.modl.chat.text.TextNormalizer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class NormalizationVectors {
    public static final String RESOURCE = "normalization-vectors.txt";

    private static final char FIELD_SEPARATOR = '\t';
    private static final int FIELDS = 3;

    private NormalizationVectors() {
    }

    public static void main(String[] args) throws IOException {
        List<Vector> vectors = read();
        List<String> mismatches = mismatches(vectors);
        String runtime = System.getProperty("java.version");
        for (String mismatch : mismatches) {
            System.err.println(mismatch);
        }
        if (!mismatches.isEmpty()) {
            System.err.println(mismatches.size() + " of " + vectors.size() + " normalization vectors differ on Java " + runtime);
            System.exit(1);
        }
        String digest = ChatRuleEngine.behaviorDigest();
        System.out.println(vectors.size() + " normalization vectors match on Java " + runtime + "; engine behavior " + digest);
        if (args.length > 0) {
            Path output = Paths.get(args[0]);
            Path parent = output.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(output, (digest + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    public static List<Vector> read() throws IOException {
        InputStream resource = NormalizationVectors.class.getResourceAsStream(RESOURCE);
        if (resource == null) {
            throw new IOException("Missing " + RESOURCE);
        }
        List<Vector> vectors = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
            int lineNumber = 0;
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                lineNumber++;
                if (!line.isEmpty()) {
                    vectors.add(Vector.parse(lineNumber, line));
                }
            }
        }
        return Collections.unmodifiableList(vectors);
    }

    public static List<String> mismatches(List<Vector> vectors) {
        List<String> mismatches = new ArrayList<>();
        for (Vector vector : vectors) {
            NormalizedText normalized = TextNormalizer.normalize(vector.input());
            if (!normalized.folded().equals(vector.folded()) || !normalized.words().equals(vector.words())) {
                mismatches.add("line " + vector.line() + ": " + escape(vector.input()) + " folds to " + escape(normalized.folded())
                        + " and normalizes to " + escape(normalized.words()) + ", expected " + escape(vector.folded()) + " and "
                        + escape(vector.words()));
            }
        }
        return Collections.unmodifiableList(mismatches);
    }

    static String escape(String text) {
        return "\"" + CodePointEscapes.escape(text) + "\"";
    }

    public static final class Vector {
        private final int line;
        private final String input;
        private final String folded;
        private final String words;

        private Vector(int line, String input, String folded, String words) {
            this.line = line;
            this.input = input;
            this.folded = folded;
            this.words = words;
        }

        static Vector parse(int line, String text) {
            List<String> fields = new ArrayList<>(FIELDS);
            int start = 0;
            for (int i = 0; i <= text.length(); i++) {
                if (i == text.length() || text.charAt(i) == FIELD_SEPARATOR) {
                    fields.add(CodePointEscapes.unescape(text.substring(start, i)));
                    start = i + 1;
                }
            }
            if (fields.size() != FIELDS) {
                throw new IllegalArgumentException("Line " + line + " has " + fields.size() + " fields, not " + FIELDS);
            }
            return new Vector(line, fields.get(0), fields.get(1), fields.get(2));
        }

        public int line() {
            return line;
        }

        public String input() {
            return input;
        }

        public String folded() {
            return folded;
        }

        public String words() {
            return words;
        }
    }
}
