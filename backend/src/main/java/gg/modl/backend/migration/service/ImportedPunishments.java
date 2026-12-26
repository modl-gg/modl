package gg.modl.backend.migration.service;

import static gg.modl.backend.database.jooq.Tables.PUNISHMENTS;
import static gg.modl.backend.database.jooq.Tables.PUNISHMENT_MODIFICATIONS;

import gg.modl.backend.database.TextLimits;
import gg.modl.backend.infrastructure.util.IdGenerator;
import gg.modl.backend.migration.validation.MigrationValidator;
import gg.modl.backend.player.data.punishment.EnforcementCategoryResolver;
import gg.modl.backend.player.data.punishment.Punishment;
import gg.modl.backend.player.data.punishment.PunishmentData;
import gg.modl.backend.player.data.punishment.PunishmentDataView;
import gg.modl.backend.player.data.punishment.PunishmentIssuerKind;
import gg.modl.backend.player.data.punishment.PunishmentModification;
import gg.modl.backend.player.data.punishment.PunishmentModificationType;
import gg.modl.backend.player.data.punishment.PunishmentStatus;
import gg.modl.backend.settings.data.PunishmentCategory;
import gg.modl.backend.settings.data.PunishmentType;
import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class ImportedPunishments {
    private static final String UNKNOWN_ISSUER = "Unknown";
    private static final String SYSTEM_ISSUER = "System";
    private static final String INACTIVE_AT_SOURCE = "Imported as already removed/inactive";
    private static final String IMPORTED_FROM = "importedFrom";
    private static final String IMPORT_DATE = "importDate";
    private static final int MAX_ORIGIN_LENGTH = 64;
    private static final int MAX_SOURCE_ID_LENGTH = 1000;
    private static final int MAX_REASON_LENGTH = 1000;

    private final MigrationValidator validator;
    private final ImportedValues values;

    ImportedPunishments(MigrationValidator validator, ImportedValues values) {
        this.validator = validator;
        this.values = values;
    }

    @Nullable
    Punishment toPunishment(Map<?, ?> source, Map<Integer, PunishmentType> typesByOrdinal) {
        String id = values.label(source.get("_id"), MAX_SOURCE_ID_LENGTH);
        Instant issued = validator.parseDate(source.get("issued"));
        if (id == null || issued == null || !(source.get("typeOrdinal") instanceof Integer typeOrdinal)
            || !PunishmentCategory.isCoreOrdinal(typeOrdinal)) {
            return null;
        }
        String issuerName = values.label(source.get("issuerName"), TextLimits.limit(PUNISHMENTS.ISSUER_NAME));
        Map<?, ?> sourceData = source.get("data") instanceof Map<?, ?> map ? map : Map.of();
        List<PunishmentModification> modifications = modifications(source.get("modifications"));
        if (modifications.isEmpty() && Boolean.FALSE.equals(sourceData.get("active"))) {
            modifications.add(inactiveAtSource(issued));
        }

        Map<String, Object> data = data(source, sourceData);
        PunishmentDataView view = PunishmentDataView.ofMap(data);
        if (modifications.stream().anyMatch(modification -> PunishmentModificationType.isPardon(modification.type()))) {
            view.setStatus(PunishmentStatus.PARDONED);
        }
        view.setEnforcementCategory(EnforcementCategoryResolver.resolve(typesByOrdinal.get(typeOrdinal), view));

        return new Punishment(
            id,
            typeOrdinal,
            Objects.requireNonNullElse(issuerName, UNKNOWN_ISSUER),
            null,
            PunishmentIssuerKind.ofImported(null, issuerName),
            issued,
            validator.parseDate(source.get("started")),
            modifications,
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            data);
    }

    private Map<String, Object> data(Map<?, ?> source, Map<?, ?> sourceData) {
        Map<String, Object> data = new HashMap<>();
        putIfPresent(data, PunishmentData.REASON, values.label(source.get("reason"), MAX_REASON_LENGTH));
        putIfPresent(data, PunishmentData.DURATION, ImportedValues.wholeNumber(source.get("duration")));
        putIfPresent(data, IMPORTED_FROM, values.label(sourceData.get(IMPORTED_FROM), MAX_ORIGIN_LENGTH));
        putIfPresent(data, IMPORT_DATE, values.label(sourceData.get(IMPORT_DATE), MAX_ORIGIN_LENGTH));
        if (Boolean.TRUE.equals(sourceData.get(PunishmentData.ALT_BLOCKING))) {
            data.put(PunishmentData.ALT_BLOCKING, true);
        }
        return data;
    }

    private static void putIfPresent(Map<String, Object> data, String key, @Nullable Object value) {
        if (value != null) {
            data.put(key, value);
        }
    }

    private static PunishmentModification inactiveAtSource(Instant issued) {
        return new PunishmentModification(IdGenerator.generateShortId(), PunishmentModificationType.SYSTEM_PARDON.name(),
            issued, SYSTEM_ISSUER, null, INACTIVE_AT_SOURCE, null, null, null);
    }

    private List<PunishmentModification> modifications(@Nullable Object source) {
        List<PunishmentModification> result = new ArrayList<>();
        for (Map<?, ?> map : ImportedValues.objects(source)) {
            Instant date = validator.parseDate(map.get("date"));
            if (date == null || !PunishmentModificationType.MANUAL_PARDON.name().equals(map.get("type"))) {
                continue;
            }
            result.add(new PunishmentModification(
                IdGenerator.generateShortId(),
                PunishmentModificationType.MANUAL_PARDON.name(),
                date,
                values.label(map.get("issuerName"), TextLimits.limit(PUNISHMENT_MODIFICATIONS.ISSUER_NAME)),
                null,
                Objects.requireNonNullElse(values.text(map.get("reason"), MAX_REASON_LENGTH), ""),
                null,
                null,
                null));
        }
        return result;
    }
}
