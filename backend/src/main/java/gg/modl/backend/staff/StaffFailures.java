package gg.modl.backend.staff;

import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;

public final class StaffFailures {
    public static final String STAFF_NOT_FOUND = "STAFF_NOT_FOUND";
    public static final String STAFF_NOT_FOUND_MESSAGE = "Staff member not found";

    private StaffFailures() {
    }

    public static ResourceNotFoundException staffNotFound() {
        return new ResourceNotFoundException(STAFF_NOT_FOUND_MESSAGE, STAFF_NOT_FOUND);
    }
}
