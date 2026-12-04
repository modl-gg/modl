package gg.modl.backend.staff.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ReservedStaffNamesTest {
    private static final List<String> OWNER_SPELLINGS = List.of("Admin", "admin", "ADMIN", "Admin ", " a.d-m_i n ", "Ａｄｍｉｎ");

    @Test
    void theOwnersNameIsReservedForEveryoneButTheOwner() {
        for (String spelling : OWNER_SPELLINGS) {
            assertThat(ReservedStaffNames.isReservedFor(spelling, UsernameHolder.STAFF)).as(spelling).isTrue();
            assertThat(ReservedStaffNames.isReservedFor(spelling, UsernameHolder.OWNER)).as(spelling).isFalse();
        }
    }

    @Test
    void systemNamesAreReservedForEveryoneIncludingTheOwner() {
        for (String reserved : List.of("Console", "SYSTEM", "A.I.", "Ｃｏｎｓｏｌｅ", "Unknown Staff")) {
            assertThat(ReservedStaffNames.isReservedFor(reserved, UsernameHolder.STAFF)).as(reserved).isTrue();
            assertThat(ReservedStaffNames.isReservedFor(reserved, UsernameHolder.OWNER)).as(reserved).isTrue();
        }
    }

    @Test
    void ordinaryNamesAndNamesThatOnlyContainTheOwnersNameStayFree() {
        for (String free : List.of("Administrator", "admin1", "TheAdmin", "helper")) {
            assertThat(ReservedStaffNames.isReservedFor(free, UsernameHolder.STAFF)).as(free).isFalse();
        }
        assertThat(ReservedStaffNames.isReservedFor(null, UsernameHolder.STAFF)).isFalse();
    }
}
