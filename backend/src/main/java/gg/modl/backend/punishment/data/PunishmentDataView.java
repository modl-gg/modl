package gg.modl.backend.punishment.data;

import gg.modl.backend.player.data.StoredInstants;
import gg.modl.backend.punishment.type.VoiceScope;
import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

public final class PunishmentDataView {
    @Nullable
    private Map<String, Object> data;
    @Nullable
    private final Consumer<Map<String, Object>> installer;

    private PunishmentDataView(@Nullable Map<String, Object> data, @Nullable Consumer<Map<String, Object>> installer) {
        this.data = data;
        this.installer = installer;
    }

    static PunishmentDataView ownedBy(@Nullable Map<String, Object> data, Consumer<Map<String, Object>> installer) {
        return new PunishmentDataView(data, installer);
    }

    public static PunishmentDataView ofMap(Map<String, Object> data) {
        return new PunishmentDataView(data, null);
    }

    @Nullable
    public Map<String, Object> asMap() {
        return data;
    }

    private Map<String, Object> mutable() {
        if (data == null) {
            data = new HashMap<>();
            if (installer != null) {
                installer.accept(data);
            }
        }
        return data;
    }

    @Nullable
    public String status() {
        return data != null && data.get(PunishmentData.STATUS) instanceof String value ? value : null;
    }

    public boolean hasStatus() {
        return data != null && data.containsKey(PunishmentData.STATUS);
    }

    public boolean isUnstarted() {
        return PunishmentStatus.UNSTARTED.equals(status());
    }

    public void setStatus(String status) {
        mutable().put(PunishmentData.STATUS, status);
    }

    public void removeStatus() {
        if (data != null) {
            data.remove(PunishmentData.STATUS);
        }
    }

    @Nullable
    public Long duration() {
        if (data == null) {
            return null;
        }
        Object value = data.get(PunishmentData.DURATION);
        if (value instanceof Long longValue) {
            return longValue;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    public void setDuration(long duration) {
        mutable().put(PunishmentData.DURATION, duration);
    }

    @Nullable
    public String reason() {
        return data != null && data.get(PunishmentData.REASON) instanceof String value ? value : null;
    }

    public void setReason(String reason) {
        mutable().put(PunishmentData.REASON, reason);
    }

    @Nullable
    public String severity() {
        return data != null && data.get(PunishmentData.SEVERITY) instanceof String value ? value : null;
    }

    public void setSeverity(String severity) {
        mutable().put(PunishmentData.SEVERITY, severity);
    }

    @Nullable
    public String offenseLevel() {
        return data != null && data.get(PunishmentData.OFFENSE_LEVEL) instanceof String value ? value : null;
    }

    public boolean hasOffenseLevel() {
        return data != null && data.containsKey(PunishmentData.OFFENSE_LEVEL);
    }

    public void setOffenseLevel(String offenseLevel) {
        mutable().put(PunishmentData.OFFENSE_LEVEL, offenseLevel);
    }

    public ResolvedCategory enforcementCategory() {
        return ResolvedCategory.fromStored(
            data != null && data.get(PunishmentData.ENFORCEMENT_CATEGORY) instanceof String value ? value : null);
    }

    public void setEnforcementCategory(ResolvedCategory enforcementCategory) {
        mutable().put(PunishmentData.ENFORCEMENT_CATEGORY, enforcementCategory.name());
    }

    public boolean altBlocking() {
        return data != null && Boolean.TRUE.equals(data.get(PunishmentData.ALT_BLOCKING));
    }

    public void setAltBlocking(boolean altBlocking) {
        mutable().put(PunishmentData.ALT_BLOCKING, altBlocking);
    }

    public boolean wipeAfterExpiry() {
        return data != null && Boolean.TRUE.equals(data.get(PunishmentData.WIPE_AFTER_EXPIRY));
    }

    public void setWipeAfterExpiry(boolean wipeAfterExpiry) {
        mutable().put(PunishmentData.WIPE_AFTER_EXPIRY, wipeAfterExpiry);
    }

    public Optional<Boolean> voiceMuteOverride() {
        return data != null && data.get(PunishmentData.VOICE_MUTE) instanceof Boolean value ? Optional.of(value) : Optional.empty();
    }

    public void setVoiceMute(boolean voiceMute) {
        mutable().put(PunishmentData.VOICE_MUTE, voiceMute);
    }

    public Optional<VoiceScope> issuedVoiceScope() {
        return data != null && data.get(PunishmentData.VOICE_SCOPE) instanceof String name
            ? VoiceScope.named(name) : Optional.empty();
    }

    public void setIssuedVoiceScope(VoiceScope scope) {
        mutable().put(PunishmentData.VOICE_SCOPE, scope.name());
    }

    public boolean silent() {
        return data != null && Boolean.TRUE.equals(data.get(PunishmentData.SILENT));
    }

    public boolean decidesSilence() {
        return data != null && data.get(PunishmentData.SILENT) instanceof Boolean;
    }

    public void setSilent(boolean silent) {
        mutable().put(PunishmentData.SILENT, silent);
    }

    public boolean statWipeCompleted() {
        return data != null && Boolean.TRUE.equals(data.get(PunishmentData.STAT_WIPE_COMPLETED));
    }

    @Nullable
    public Instant statWipeCompletedAt() {
        return data != null ? StoredInstants.of(data.get(PunishmentData.STAT_WIPE_COMPLETED_AT)) : null;
    }

    public void markStatWipeCompleted(Instant completedAt) {
        Map<String, Object> values = mutable();
        values.put(PunishmentData.STAT_WIPE_COMPLETED, true);
        values.put(PunishmentData.STAT_WIPE_COMPLETED_AT, completedAt);
    }

    public boolean removePendingAcknowledgement() {
        return data != null && Boolean.TRUE.equals(data.remove(PunishmentData.PENDING_ACKNOWLEDGEMENT));
    }

    @Nullable
    public String linkedBanId() {
        return data != null && data.get(PunishmentData.LINKED_BAN_ID) instanceof String value ? value : null;
    }

    public void setLinkedBanId(String linkedBanId) {
        mutable().put(PunishmentData.LINKED_BAN_ID, linkedBanId);
    }

    @Nullable
    public String linkedBanParentUuid() {
        return data != null && data.get(PunishmentData.LINKED_BAN_PARENT_UUID) instanceof String value ? value : null;
    }

    public void setLinkedBanParentUuid(String linkedBanParentUuid) {
        mutable().put(PunishmentData.LINKED_BAN_PARENT_UUID, linkedBanParentUuid);
    }

    public void removeOptions() {
        if (data != null) {
            data.remove(PunishmentData.ALT_BLOCKING);
            data.remove(PunishmentData.WIPE_AFTER_EXPIRY);
        }
    }

    @Nullable
    public String blockedName() {
        return data != null && data.get(PunishmentData.BLOCKED_NAME) instanceof String value ? value : null;
    }

    public void setBlockedName(String blockedName) {
        mutable().put(PunishmentData.BLOCKED_NAME, blockedName);
    }

    public void removeBlockedName() {
        if (data != null) {
            data.remove(PunishmentData.BLOCKED_NAME);
        }
    }

    @Nullable
    public String blockedSkin() {
        return data != null && data.get(PunishmentData.BLOCKED_SKIN) instanceof String value ? value : null;
    }

    public void setBlockedSkin(String blockedSkin) {
        mutable().put(PunishmentData.BLOCKED_SKIN, blockedSkin);
    }

    public void removeBlockedSkin() {
        if (data != null) {
            data.remove(PunishmentData.BLOCKED_SKIN);
        }
    }

    @Nullable
    public String appealOutcome() {
        return data != null && data.get(PunishmentData.APPEAL_OUTCOME) instanceof String value ? value : null;
    }

    public void setAppealOutcome(String appealOutcome) {
        mutable().put(PunishmentData.APPEAL_OUTCOME, appealOutcome);
    }

    @Nullable
    public String appealTicketId() {
        return data != null && data.get(PunishmentData.APPEAL_TICKET_ID) instanceof String value ? value : null;
    }

    public void setAppealTicketId(String appealTicketId) {
        mutable().put(PunishmentData.APPEAL_TICKET_ID, appealTicketId);
    }

    public Map<String, Object> extra() {
        if (data == null) {
            return Map.of();
        }
        Map<String, Object> extra = new HashMap<>(data);
        PunishmentData.STRUCTURED_KEYS.forEach(extra::remove);
        return extra;
    }
}
