package gg.modl.chat.rules;

import gg.modl.chat.text.BundledResource;
import gg.modl.chat.text.Sha256;
import gg.modl.chat.text.TextNormalizer;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

final class TopLevelDomains {
    static final String RESOURCE = "top-level-domains.txt";
    static final String FORMAT = "modl-top-level-domains 1";

    private static final String VERSION_PREFIX = "version ";

    static final TopLevelDomains INSTANCE = load();

    private final String version;
    private final String sha256;
    private final Set<String> labels;

    private TopLevelDomains(String version, String sha256, Set<String> labels) {
        this.version = version;
        this.sha256 = sha256;
        this.labels = labels;
    }

    private static TopLevelDomains load() {
        byte[] bytes = BundledResource.bytes(TopLevelDomains.class, RESOURCE);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8))) {
            if (!FORMAT.equals(reader.readLine())) {
                throw new IllegalStateException(RESOURCE + " is not a modl top-level domain table");
            }
            String versionLine = reader.readLine();
            if (versionLine == null || !versionLine.startsWith(VERSION_PREFIX)) {
                throw new IllegalStateException(RESOURCE + " names no version");
            }
            Set<String> labels = new HashSet<>();
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (!line.isEmpty()) {
                    labels.add(TextNormalizer.fold(line));
                }
            }
            return new TopLevelDomains(versionLine.substring(VERSION_PREFIX.length()), Sha256.hex(bytes), Collections.unmodifiableSet(labels));
        } catch (IOException e) {
            throw new IllegalStateException(RESOURCE + " cannot be read", e);
        }
    }

    boolean contains(String foldedLabel) {
        return labels.contains(foldedLabel);
    }

    String version() {
        return version;
    }

    String sha256() {
        return sha256;
    }

    int size() {
        return labels.size();
    }
}
