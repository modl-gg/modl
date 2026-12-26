package gg.modl.backend.hostedimport.model;

import gg.modl.backend.content.CappedText;
import java.util.ArrayList;
import java.util.List;

public record IssueEntry(long count, List<String> samples) {
    public static final int MAX_SAMPLES = 5;
    private static final int MAX_SAMPLE_LENGTH = 128;

    public IssueEntry {
        samples = List.copyOf(samples);
    }

    public IssueEntry plus(IssueEntry other) {
        List<String> merged = new ArrayList<>(samples);
        for (String sample : other.samples) {
            if (merged.size() >= MAX_SAMPLES) {
                break;
            }
            if (!merged.contains(sample)) {
                merged.add(sample);
            }
        }
        return new IssueEntry(count + other.count, merged);
    }

    public static IssueEntry of(String sample) {
        return new IssueEntry(1, sample.isEmpty() ? List.of() : List.of(CappedText.of(sample, MAX_SAMPLE_LENGTH)));
    }
}
