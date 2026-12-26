package gg.modl.backend.staff.service;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SupportedLanguages;
import gg.modl.backend.staff.data.Staff;
import gg.modl.backend.staff.data.StaffNameKey;
import gg.modl.backend.staff.repository.StaffRepository;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.backend.ticket.service.TicketPanelInvalidation;
import java.time.Clock;
import java.util.Map;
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
    private final TicketRepository ticketRepository;
    private final TicketPanelInvalidation ticketPanelInvalidation;
    private final StaffChanges staffChanges;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public Optional<Staff> updateProfile(Server server, String email, @Nullable String newUsername,
                                         @Nullable String newLanguage, @Nullable String newDateFormat) {
        String username = newUsername == null ? null : StaffUsernames.normalized(newUsername);
        requireSupported(newLanguage, newDateFormat);
        boolean changeRequested = username != null || newLanguage != null || newDateFormat != null;
        return unitOfWork.write(() -> (changeRequested
                ? ownerStaffRecords.findOrCreate(server, email)
                : staffRepository.findByEmail(email))
            .flatMap(staff -> storeProfile(server, staff, username, newLanguage, newDateFormat)));
    }

    private static void requireSupported(@Nullable String language, @Nullable String dateFormat) {
        if (language != null && !SupportedLanguages.isSupported(language)) {
            throw new ValidationException("This language is not supported", LANGUAGE_UNSUPPORTED);
        }
        if (dateFormat != null && !Staff.isSupportedDateFormat(dateFormat)) {
            throw new ValidationException("This date format is not supported", DATE_FORMAT_UNSUPPORTED);
        }
    }

    private Optional<Staff> storeProfile(Server server, Staff staff, @Nullable String newUsername, @Nullable String language,
                                         @Nullable String dateFormat) {
        String username = changedUsername(server, staff, newUsername);
        if (username == null && language == null && dateFormat == null) {
            return Optional.of(staff);
        }
        String staffId = staff.requireId();
        if (username != null) {
            keepAssignedTickets(server, staff.getUsername(), username);
        }
        if (!staffRepository.updateProfile(staffId, username, language, dateFormat, clock.instant())) {
            return Optional.empty();
        }
        Optional<Staff> stored = staffRepository.findById(staffId);
        stored.ifPresent(changed -> {
            if (username != null) {
                staffChanges.accessChanged(server, changed.getEmail());
            } else {
                staffChanges.profileChanged(server, changed.getEmail());
            }
        });
        return stored;
    }

    private void keepAssignedTickets(Server server, String previousUsername, String newUsername) {
        String previousKey = StaffNameKey.of(previousUsername);
        String newKey = StaffNameKey.of(newUsername);
        if (!previousKey.equals(newKey)) {
            ticketRepository.renameAssignees(Map.of(previousKey, newKey));
            ticketPanelInvalidation.afterCommit(server);
        }
    }

    @Nullable
    private String changedUsername(Server server, Staff staff, @Nullable String newUsername) {
        if (newUsername == null || newUsername.equals(staff.getUsername())) {
            return null;
        }
        StaffUsernames.requireUnreserved(newUsername, UsernameHolder.of(server, staff.getEmail()));
        if (staffRepository.existsByUsernameExcludingId(newUsername, staff.requireId())) {
            throw StaffUsernames.taken();
        }
        return newUsername;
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
