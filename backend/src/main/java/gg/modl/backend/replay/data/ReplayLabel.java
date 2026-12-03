package gg.modl.backend.replay.data;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

@Data
@NoArgsConstructor
public class ReplayLabel {
    public static final int MAX_PLAYERS = 20;
    public static final int UUID_MAX_LENGTH = 64;
    public static final int PLAYER_NAME_MAX_LENGTH = 64;
    public static final int VERDICT_MAX_LENGTH = 32;
    public static final int MIN_CONFIDENCE = 0;
    public static final int MAX_CONFIDENCE = 100;
    public static final int MAX_CHEATS = 20;
    public static final int NOTES_MAX_LENGTH = 2000;
    public static final int CHEAT_TYPE_MAX_LENGTH = 64;
    public static final int MAX_TIME_RANGES = 50;
    public static final long MAX_TIME_RANGE_MS = 24L * 60L * 60L * 1000L;

    @NotBlank
    @Size(max = UUID_MAX_LENGTH)
    private String uuid;
    @Size(max = PLAYER_NAME_MAX_LENGTH)
    private @Nullable String playerName;
    @NotBlank
    @Size(max = VERDICT_MAX_LENGTH)
    private String verdict;
    @Min(MIN_CONFIDENCE)
    @Max(MAX_CONFIDENCE)
    private int confidence;
    @Size(max = MAX_CHEATS)
    private List<@Valid CheatDetail> cheats;
    @Size(max = NOTES_MAX_LENGTH)
    private @Nullable String notes;

    @Data
    @NoArgsConstructor
    public static class CheatDetail {
        @NotBlank
        @Size(max = CHEAT_TYPE_MAX_LENGTH)
        private String type;
        @Size(max = MAX_TIME_RANGES)
        private List<@Valid TimeRange> timeRanges;
    }

    @Data
    @NoArgsConstructor
    public static class TimeRange {
        @Min(0)
        @Max(MAX_TIME_RANGE_MS)
        private long startMs;
        @Min(0)
        @Max(MAX_TIME_RANGE_MS)
        private long endMs;

        @AssertTrue(message = "endMs must be greater than or equal to startMs")
        public boolean isRangeValid() {
            return endMs >= startMs;
        }
    }
}
