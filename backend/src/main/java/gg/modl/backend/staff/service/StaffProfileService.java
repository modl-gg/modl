package gg.modl.backend.staff.service;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SupportedLanguages;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.repository.StaffRepository;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StaffProfileService {
    static final String LANGUAGE_UNSUPPORTED = "PROFILE_LANGUAGE_UNSUPPORTED";
    static final String DATE_FORMAT_UNSUPPORTED = "PROFILE_DATE_FORMAT_UNSUPPORTED";

    private final StaffRepository staffRepository;
    private final OwnerStaffRecords ownerStaffRecords;
    private final StaffChanges staffChanges;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public Optional<Staff> updateProfile(Server server, String email, @Nullable String newLanguage, @Nullable String newDateFormat) {
        requireSupported(newLanguage, newDateFormat);
        return unitOfWork.write(() -> newLanguage == null && newDateFormat == null
            ? staffRepository.findByEmail(email)
            : ownerStaffRecords.findOrCreate(server, email).flatMap(staff -> storeProfile(server, staff, newLanguage, newDateFormat)));
    }

    private static void requireSupported(@Nullable String language, @Nullable String dateFormat) {
        if (language != null && !SupportedLanguages.isSupported(language)) {
            throw new ValidationException("This language is not supported", LANGUAGE_UNSUPPORTED);
        }
        if (dateFormat != null && !Staff.isSupportedDateFormat(dateFormat)) {
            throw new ValidationException("This date format is not supported", DATE_FORMAT_UNSUPPORTED);
        }
    }

    private Optional<Staff> storeProfile(Server server, Staff staff, @Nullable String language, @Nullable String dateFormat) {
        String staffId = staff.requireId();
        if (!staffRepository.updateProfile(staffId, language, dateFormat, clock.instant())) {
            return Optional.empty();
        }
        Optional<Staff> stored = staffRepository.findById(staffId);
        stored.ifPresent(changed -> staffChanges.profileChanged(server, changed.getEmail()));
        return stored;
    }

    public boolean isStaffEmailInUse(Server server, String newEmail, String excludingCurrentEmail) {
        return staffRepository.existsByEmailExcluding(newEmail, excludingCurrentEmail);
    }

    public Optional<Staff> applyStaffEmailChange(Server server, String currentEmail, String newEmail) {
        return unitOfWork.write(() -> staffRepository.findByEmail(currentEmail).flatMap(staff -> {
            String staffId = staff.requireId();
            if (!staffRepository.updateEmail(staffId, newEmail, clock.instant())) {
                return Optional.empty();
            }
            Optional<Staff> stored = staffRepository.findById(staffId);
            stored.ifPresent(changed -> staffChanges.profileChanged(server, currentEmail, changed.getEmail()));
            return stored;
        }));
    }
}
