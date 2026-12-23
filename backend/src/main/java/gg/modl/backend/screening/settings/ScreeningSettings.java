package gg.modl.backend.screening.settings;

import gg.modl.backend.ai.http.AiResolvedScope;
import gg.modl.backend.settings.acknowledgement.ProcessingAcknowledgements;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record ScreeningSettings(
    @Nullable ScreeningKind kind,
    @Nullable String moderationApiKey,
    @Nullable String guardBaseUrl,
    @Nullable String guardKey,
    @Nullable String guardModel,
    @Nullable ScreenUsageLimits limits,
    long limitsVersion,
    @Nullable ProcessingAcknowledgements acknowledgements,
    @Nullable Long verifiedAt,
    @Nullable String verifiedFingerprint,
    @Nullable AiResolvedScope resolvedScope
) {
    public static final ScreeningSettings EMPTY = new ScreeningSettings(null, null, null, null, null, null, 0L, null, null, null, null);

    public ScreeningKind effectiveKind() {
        return kind == null ? ScreeningKind.NONE : kind;
    }

    public ScreenUsageLimits effectiveLimits() {
        return limits != null && limits.withinBounds() ? limits : ScreenUsageLimits.DEFAULTS;
    }

    public ProcessingAcknowledgements effectiveAcknowledgements() {
        return acknowledgements == null ? ProcessingAcknowledgements.NONE : acknowledgements;
    }

    public ScreeningSettings withConnection(ScreeningKind nextKind, @Nullable String nextModerationKey, @Nullable String nextGuardUrl,
                                            @Nullable String nextGuardKey, @Nullable String nextGuardModel) {
        return new ScreeningSettings(nextKind, nextModerationKey, nextGuardUrl, nextGuardKey, nextGuardModel, limits, limitsVersion,
            acknowledgements, verifiedAt, verifiedFingerprint, Objects.equals(nextGuardUrl, guardBaseUrl) ? resolvedScope : null);
    }

    public ScreeningSettings withLimits(ScreenUsageLimits next) {
        return next.equals(effectiveLimits()) ? this : new ScreeningSettings(kind, moderationApiKey, guardBaseUrl, guardKey, guardModel,
            next, limitsVersion + 1, acknowledgements, verifiedAt, verifiedFingerprint, resolvedScope);
    }

    public ScreeningSettings withAcknowledgements(ProcessingAcknowledgements next) {
        return new ScreeningSettings(kind, moderationApiKey, guardBaseUrl, guardKey, guardModel, limits, limitsVersion, next, verifiedAt,
            verifiedFingerprint, resolvedScope);
    }

    public ScreeningSettings verified(String fingerprint, long at, @Nullable AiResolvedScope scope) {
        return new ScreeningSettings(kind, moderationApiKey, guardBaseUrl, guardKey, guardModel, limits, limitsVersion, acknowledgements,
            at, fingerprint, scope == null ? resolvedScope : scope);
    }

    @Override
    public String toString() {
        return "ScreeningSettings[kind=" + kind + ", moderationApiKey=" + (moderationApiKey == null ? "none" : "set") + ", guardBaseUrl="
            + guardBaseUrl + ", guardKey=" + (guardKey == null ? "none" : "set") + ", guardModel=" + guardModel + "]";
    }
}
