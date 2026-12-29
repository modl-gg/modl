package gg.modl.backend.imports.service;

import gg.modl.backend.content.CappedText;
import gg.modl.backend.database.text.StorableText;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class MigrationValidator {
    public static final int MAX_PLAYER_RECORDS = 1_000_000;

    private static final Instant EARLIEST_DATE = Instant.parse("0001-01-01T00:00:00Z");
    private static final Instant LATEST_DATE = Instant.parse("9999-12-31T23:59:59.999Z");

    public Optional<String> playersFieldProblem(boolean playersIsArray) {
        return playersIsArray ? Optional.empty() : Optional.of("'players' field must be an array");
    }

    public Optional<String> declaredCountProblem(@Nullable Integer declaredPlayerCount) {
        if (declaredPlayerCount != null && declaredPlayerCount <= 0) {
            return Optional.of("Players array cannot be empty");
        }
        if (declaredPlayerCount != null && declaredPlayerCount > MAX_PLAYER_RECORDS) {
            return Optional.of("Players array exceeds maximum length of 1,000,000");
        }
        return Optional.empty();
    }

    public String missingPlayersProblem() {
        return "Missing 'players' field";
    }

    public String duplicateFieldProblem(String field) {
        return "Duplicate '" + field + "' field";
    }

    public String sanitizeString(String input, int maxCodePoints) {
        return CappedText.of(StorableText.strip(input).replace("\r", "").trim(), maxCodePoints).trim();
    }

    public @Nullable Instant parseDate(@Nullable Object dateObj) {
        Instant parsed = readDate(dateObj);
        return parsed != null && !parsed.isBefore(EARLIEST_DATE) && !parsed.isAfter(LATEST_DATE) ? parsed : null;
    }

    private @Nullable Instant readDate(@Nullable Object dateObj) {
        if (dateObj == null) {
            return null;
        }

        if (dateObj instanceof Instant date) {
            return date;
        }

        if (dateObj instanceof Number number) {
            return epochToDate(number.longValue());
        }

        if (dateObj instanceof String dateStr) {
            try {
                return Instant.parse(dateStr);
            } catch (DateTimeParseException e) {
                try {
                    return epochToDate(Long.parseLong(dateStr));
                } catch (NumberFormatException ex) {
                    log.debug("Skipped an unparsable date in the import file");
                    return null;
                }
            }
        }

        return null;
    }

    private @Nullable Instant epochToDate(long timestamp) {
        if (timestamp > 100_000_000_000L) {
            return Instant.ofEpochMilli(timestamp);
        }
        if (timestamp < EARLIEST_DATE.getEpochSecond()) {
            return null;
        }
        return Instant.ofEpochSecond(timestamp);
    }
}
