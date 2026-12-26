package gg.modl.backend.hostedimport.mapping;

import static gg.modl.backend.database.jooq.Tables.STAFF;

import gg.modl.backend.hostedimport.archive.ArchiveDocument;
import gg.modl.backend.settings.data.SupportedLanguages;
import gg.modl.backend.staff.data.Staff;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public final class StaffRecords {
    private StaffRecords() {
    }

    public static Staff toStaff(StaffPlan.Candidate candidate, ImportFit fit, Instant fallback) {
        ArchiveDocument source = candidate.source();
        Instant created = Objects.requireNonNullElse(source.instant("createdAt"), fallback);
        String language = source.string("language");
        String dateFormat = source.text("dateFormat");
        return Staff.builder()
            .id(candidate.targetId())
            .email(candidate.email())
            .username(fit.column(STAFF.USERNAME, candidate.username().trim()))
            .roleId(candidate.roleId())
            .language(language != null && SupportedLanguages.isSupported(language) ? language : SupportedLanguages.DEFAULT)
            .dateFormat(Staff.supportedDateFormatOrDefault(dateFormat))
            .lastSeen(source.instant("lastSeen"))
            .createdAt(created)
            .updatedAt(Objects.requireNonNullElse(source.instant("updatedAt"), created))
            .build();
    }

    public static boolean isActiveSubscription(ArchiveDocument subscription) {
        return !Boolean.FALSE.equals(subscription.boolOrNull("active"));
    }

    @Nullable
    public static String subscribedTicket(ArchiveDocument subscription) {
        return subscription.idOf("ticketId");
    }
}
