package gg.modl.backend.punishment.type;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import gg.modl.backend.infrastructure.validation.RequestValidationLimits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PunishmentType {
    private @Nullable Integer id;
    private @Nullable String name;
    private @Nullable String category;
    private @Nullable Boolean customizable;
    private @Nullable Integer ordinal;

    @Valid
    private @Nullable PunishmentDurations durations;

    private @Nullable Boolean singleSeverityPunishment;
    @Valid
    private @Nullable OffenseLevelDurations singleSeverityDurations;
    @Min(RequestValidationLimits.PUNISHMENT_POINTS_MIN)
    @Max(RequestValidationLimits.PUNISHMENT_POINTS_MAX)
    private @Nullable Integer singleSeverityPoints;

    @Valid
    private @Nullable PunishmentPoints points;
    @Min(RequestValidationLimits.PUNISHMENT_POINTS_MIN)
    @Max(RequestValidationLimits.PUNISHMENT_POINTS_MAX)
    private @Nullable Integer customPoints;

    private @Nullable String staffDescription;
    private @Nullable String playerDescription;

    private @Nullable Boolean canBeAltBlocking;
    private @Nullable Boolean canBeStatWiping;
    private @Nullable Boolean appealable;

    private @Nullable AppealForm appealForm;

    private @Nullable Boolean permanentUntilSkinChange;
    private @Nullable Boolean permanentUntilUsernameChange;

    private @Nullable VoiceScope voiceScope;

    private @Nullable Boolean silentByDefault;

    public boolean isSocial() {
        return "Social".equalsIgnoreCase(category);
    }

    public boolean isGameplay() {
        return "Gameplay".equalsIgnoreCase(category);
    }

    public boolean isAdministrative() {
        return "Administrative".equalsIgnoreCase(category);
    }

    public boolean isBan() {
        return PunishmentCategory.fromCoreOrdinal(ordinal) == PunishmentCategory.BAN;
    }

    public boolean isMute() {
        return PunishmentCategory.fromCoreOrdinal(ordinal) == PunishmentCategory.MUTE;
    }

    public boolean producesMutes() {
        return isMute() || (!PunishmentCategory.isCoreOrdinal(ordinal) && durationsInEffect().stream().anyMatch(DurationDetail::isMute));
    }

    public VoiceScope voiceScope() {
        return VoiceScope.orDefault(voiceScope);
    }

    public Optional<VoiceScope> mutingVoiceScope() {
        return producesMutes() ? Optional.of(voiceScope()) : Optional.empty();
    }

    public PunishmentType withVoiceScopeOnlyForMutes() {
        return producesMutes() || voiceScope == null ? this : toBuilder().voiceScope(null).build();
    }

    public boolean offersVoiceToggle() {
        return voiceToggleDefault().isPresent();
    }

    public Optional<Boolean> voiceToggleDefault() {
        return producesMutes() ? voiceScope().voiceToggleDefault() : Optional.empty();
    }

    public boolean silentByDefault() {
        return Optional.ofNullable(silentByDefault)
            .or(() -> DefaultPunishmentTypes.find(ordinal).map(PunishmentType::getSilentByDefault))
            .orElse(false);
    }

    public boolean isKick() {
        return PunishmentCategory.fromCoreOrdinal(ordinal) == PunishmentCategory.KICK;
    }

    public int getPointsForSeverity(@Nullable String severity) {
        if (isSingleSeverityPunishment() && singleSeverityPoints != null) {
            return singleSeverityPoints;
        }
        if (points != null) {
            return points.getForSeverity(severity);
        }
        return customPoints != null ? customPoints : 0;
    }

    public List<DurationDetail> durationsInEffect() {
        if (restrictsIdentity()) {
            return List.of();
        }
        if (isSingleSeverityPunishment() && singleSeverityDurations != null) {
            return singleSeverityDurations.configured();
        }
        return durations != null ? durations.configured() : List.of();
    }

    public boolean isSingleSeverityPunishment() {
        return singleSeverityPunishment != null && singleSeverityPunishment;
    }

    public @Nullable DurationDetail getDurationDetail(String severity, String offenseLevel) {
        if (isSingleSeverityPunishment() && singleSeverityDurations != null) {
            return singleSeverityDurations.getForOffenseLevel(offenseLevel);
        }
        if (durations != null) {
            return durations.getDuration(severity, offenseLevel);
        }
        return null;
    }

    public boolean isCustomizable() {
        return customizable != null && customizable;
    }

    public boolean isCanBeAltBlocking() {
        return canBeAltBlocking != null && canBeAltBlocking;
    }

    public boolean isCanBeStatWiping() {
        return canBeStatWiping != null && canBeStatWiping;
    }

    public boolean isAppealable() {
        return appealable != null && appealable;
    }

    public boolean isPermanentUntilSkinChange() {
        return permanentUntilSkinChange != null && permanentUntilSkinChange;
    }

    public boolean isPermanentUntilUsernameChange() {
        return permanentUntilUsernameChange != null && permanentUntilUsernameChange;
    }

    public boolean acceptsAiSuggestions() {
        return SeverityLevel.LEVELS.stream().allMatch(this::acceptsAiSuggestion);
    }

    public boolean acceptsAiSuggestion(String severity) {
        if (PunishmentCategory.isCoreOrdinal(ordinal) || restrictsIdentity()) {
            return false;
        }
        return isKick() || hasLengthForEveryLevel(SeverityLevel.normalize(severity), detail -> true);
    }

    public boolean hasLengthForEveryLevel(Predicate<DurationDetail> accepted) {
        return SeverityLevel.LEVELS.stream().allMatch(severity -> hasLengthForEveryLevel(severity, accepted));
    }

    private boolean hasLengthForEveryLevel(String severity, Predicate<DurationDetail> accepted) {
        return OffenseLevelDurations.OFFENSE_LEVELS.stream()
            .map(level -> PunishmentDurationResolver.resolveDetail(this, severity, level))
            .allMatch(detail -> detail != null && accepted.test(detail));
    }

    public boolean restrictsIdentity() {
        return !PunishmentCategory.isCoreOrdinal(ordinal) && (isPermanentUntilUsernameChange() || isPermanentUntilSkinChange());
    }
}
