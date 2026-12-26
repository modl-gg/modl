package gg.modl.minecraft.api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

@Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class Punishment {
    public static final String DATA_KEY_WIPE_AFTER_EXPIRY = "wipeAfterExpiry", DATA_KEY_STATUS = "status",
            DATA_KEY_TYPE_NAME = "typeName", DATA_KEY_VOICE_MUTE = "voiceMute", STATUS_UNSTARTED = "Unstarted";

    private static final String DATA_KEY_ACTIVE = "active",
            DATA_KEY_EXPIRES = "expires", DATA_KEY_DURATION = "duration", DATA_KEY_REASON = "reason";

    private String id;
    private String issuerName;
    private @Nullable Instant issued;
    private @Nullable Instant started;
    private @Nullable Type type;
    private @Nullable Integer typeOrdinal;
    private @Nullable List<Modification> modifications;
    private @Nullable List<Note> notes;
    private @Nullable List<Evidence> evidence;
    private @Nullable List<String> attachedTicketIds;
    private @Nullable Map<String, Object> dataMap;
    private @Nullable List<MuteSlot> channels;
    private @Nullable Boolean voiceChoice;
    private @Nullable EnforcementCategory category;

    public Map<String, Object> getDataMap() {
        return dataMap != null ? dataMap : Collections.emptyMap();
    }

    public List<Modification> getModifications() {
        return modifications != null ? modifications : Collections.emptyList();
    }

    public List<Note> getNotes() {
        return notes != null ? notes : Collections.emptyList();
    }

    public List<Note> getStaffNotes() {
        List<Note> all = getNotes();
        String reason = getIssuedReason();
        if (all.isEmpty() || reason == null || !reason.equals(all.get(0).getText())) return all;
        return all.subList(1, all.size());
    }

    public List<Evidence> getEvidence() {
        return evidence != null ? evidence : Collections.emptyList();
    }

    public List<String> getAttachedTicketIds() {
        return attachedTicketIds != null ? attachedTicketIds : Collections.emptyList();
    }

    public int getTypeOrdinal() {
        if (typeOrdinal != null) return typeOrdinal;
        return type != null ? type.getValue() : 0;
    }

    public boolean isBanType() {
        return category != null ? category == EnforcementCategory.BAN
                : PunishmentTypeClassifiers.active().isBan(getTypeOrdinal());
    }

    public boolean isMuteType() {
        return category != null ? category == EnforcementCategory.MUTE
                : PunishmentTypeClassifiers.active().isMute(getTypeOrdinal());
    }

    public boolean isKickType() {
        return PunishmentTypeClassifiers.active().isKick(getTypeOrdinal());
    }

    public @Nullable String getTypeName() {
        Object typeName = getDataMap().get(DATA_KEY_TYPE_NAME);
        return typeName instanceof String && !((String) typeName).isEmpty() ? (String) typeName : null;
    }

    public @Nullable String getPlayerFacingReason(@Nullable String typeDescription) {
        return PlayerFacingReason.of(getTypeOrdinal(), getIssuedReason(), typeDescription);
    }

    public @Nullable String getIssuedReason() {
        Object reason = getDataMap().get(DATA_KEY_REASON);
        return reason instanceof String && !((String) reason).trim().isEmpty() ? (String) reason : null;
    }

    public @Nullable Instant getExpires() {
        Object expires = getDataMap().get(DATA_KEY_EXPIRES);
        return expires instanceof Number ? Instant.ofEpochMilli(((Number) expires).longValue()) : null;
    }

    public boolean isActive() {
        if (isKickType()) return false;

        Map<String, Object> map = getDataMap();

        Object activeFlag = map.get(DATA_KEY_ACTIVE);
        if (activeFlag instanceof Boolean && !((Boolean) activeFlag)) return false;

        if (isUnstarted()) return false;

        if ((isBanType() || isMuteType()) && started == null) return false;

        if (hasEndedEnforcement()) return false;

        Instant expiry = getEffectiveExpiry();
        return expiry == null || expiry.toEpochMilli() >= System.currentTimeMillis();
    }

    public boolean isUnstarted() {
        return STATUS_UNSTARTED.equals(getDataMap().get(DATA_KEY_STATUS));
    }

    public boolean hasEnded(long now) {
        if (isKickType() || hasEndedEnforcement()) return true;
        if (started == null || isUnstarted()) return false;
        Instant expiry = getEffectiveExpiry();
        return expiry != null && expiry.toEpochMilli() < now;
    }

    private boolean hasEndedEnforcement() {
        for (Modification mod : getModifications()) {
            if (mod.getType() != null && mod.getType().endsEnforcement()) return true;
        }
        return false;
    }

    public @Nullable Instant getPardonDate() {
        return getLastModificationDate(Modification.Type::isPardon);
    }

    public @Nullable Instant getRollbackDate() {
        return getLastModificationDate(Modification.Type.ROLLBACK::equals);
    }

    private @Nullable Instant getLastModificationDate(Predicate<Modification.Type> matcher) {
        Modification modification = getLastModification(matcher);
        return modification != null ? modification.getIssued() : null;
    }

    private @Nullable Modification getLastModification(Predicate<Modification.Type> matcher) {
        return Modification.lastOf(getModifications(), matcher);
    }

    private @Nullable Modification getLastDurationChange() {
        return getLastModification(Modification.Type::isDurationChange);
    }

    public List<MuteSlot> getChannels() {
        return channels != null ? channels : Collections.emptyList();
    }

    public boolean mutes(MuteSlot slot) {
        return getChannels().contains(slot);
    }

    public boolean isWipeAfterExpiry() {
        return Boolean.TRUE.equals(getDataMap().get(DATA_KEY_WIPE_AFTER_EXPIRY));
    }

    public @Nullable Instant getDurationStart() {
        Instant startedAt = started;
        if (startedAt == null) return null;
        Modification change = getLastDurationChange();
        Instant changedAt = change != null ? change.getIssued() : null;
        return changedAt != null && changedAt.isAfter(startedAt) ? changedAt : startedAt;
    }

    public @Nullable Instant getEffectiveExpiry() {
        Modification change = getLastDurationChange();
        if (change == null) {
            Instant recordedExpiry = getExpires();
            if (recordedExpiry != null) return recordedExpiry;
        }

        Long duration = getEffectiveDuration();
        Instant durationStart = getDurationStart();
        if (duration == null || durationStart == null) return null;
        return Instant.ofEpochMilli(saturatedPlus(durationStart.toEpochMilli(), duration));
    }

    public boolean endsEarlierWith(@Nullable Long newDurationMs, long nowMs) {
        if (isKickType() || hasEndedEnforcement() || newDurationMs == null || newDurationMs <= 0) return false;
        Modification change = getLastDurationChange();
        Long currentDuration = change != null ? change.getEffectiveDuration() : getDuration();
        if (currentDuration == null || currentDuration <= 0) return true;
        Instant startedAt = started;
        Instant durationStart = getDurationStart();
        if (startedAt == null || durationStart == null || isUnstarted()) {
            return newDurationMs < currentDuration;
        }
        long currentEnd = saturatedPlus(durationStart.toEpochMilli(), currentDuration);
        return saturatedPlus(Math.max(startedAt.toEpochMilli(), nowMs), newDurationMs) < currentEnd;
    }

    private static long saturatedPlus(long base, long durationMs) {
        return durationMs > Long.MAX_VALUE - base ? Long.MAX_VALUE : base + durationMs;
    }

    @Getter
    public enum Type {
        KICK(0),
        MUTE(1),
        BAN(2),
        SECURITY_BAN(3),
        LINKED_BAN(4),
        BLACKLIST(5);

        private final int value;

        Type(int value) {
            this.value = value;
        }
    }

    public @Nullable Long getDuration() {
        Object duration = getDataMap().get(DATA_KEY_DURATION);
        if (duration instanceof Number) return ((Number) duration).longValue();
        return null;
    }

    public @Nullable Long getEffectiveDuration() {
        return Modification.effectiveDuration(getModifications(), getDuration());
    }
}
