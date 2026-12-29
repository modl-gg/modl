package gg.modl.backend.punishment.enforcement;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class OffenderThresholdSettings {
    @Builder.Default
    private CategoryThresholds social = new CategoryThresholds(4, 8);

    @Builder.Default
    private CategoryThresholds gameplay = new CategoryThresholds(5, 10);

    public static OffenderThresholdSettings defaults() {
        return OffenderThresholdSettings.builder().build();
    }

    public OffenderLevel socialLevel(int points) {
        return social.levelFor(points);
    }

    public OffenderLevel gameplayLevel(int points) {
        return gameplay.levelFor(points);
    }

    public OffenderLevel levelFor(int points, boolean isSocial) {
        return isSocial ? socialLevel(points) : gameplayLevel(points);
    }

    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CategoryThresholds {
        private int medium;

        private int habitual;

        private int pointExpiryMonths = 24;

        public CategoryThresholds(int medium, int habitual) {
            this.medium = medium;
            this.habitual = habitual;
            this.pointExpiryMonths = 24;
        }

        public CategoryThresholds(int medium, int habitual, int pointExpiryMonths) {
            this.medium = medium;
            this.habitual = habitual;
            this.pointExpiryMonths = pointExpiryMonths;
        }

        @JsonIgnore
        public long getPointExpiryMs() {
            return (long) pointExpiryMonths * 30L * 24L * 60L * 60L * 1000L;
        }

        public OffenderLevel levelFor(int points) {
            if (points >= habitual) {
                return OffenderLevel.HABITUAL;
            }
            return points >= medium ? OffenderLevel.MEDIUM : OffenderLevel.FIRST;
        }
    }
}
