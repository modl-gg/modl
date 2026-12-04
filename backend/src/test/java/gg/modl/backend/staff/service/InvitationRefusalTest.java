package gg.modl.backend.staff.service;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.exception.ForbiddenException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class InvitationRefusalTest {

    @Test
    void addressesRefusedForOneReasonAnswerWithThatReason() {
        assertThat(InvitationRefusal.common(List.of(InvitationRefusal.ALREADY_PENDING, InvitationRefusal.ALREADY_PENDING)))
            .isEqualTo(InvitationRefusal.ALREADY_PENDING);
    }

    @Test
    void addressesRefusedForDifferentReasonsAnswerThatNoneWasSent() {
        assertThat(InvitationRefusal.common(List.of(InvitationRefusal.INVALID_EMAIL, InvitationRefusal.ALREADY_STAFF)))
            .isEqualTo(InvitationRefusal.NONE_SENT);
    }

    @Test
    void anApplicationRefusalKeepsItsStatusCodeAndMessage() {
        InvitationRefusal refusal = InvitationRefusal.of(new ForbiddenException("No", "ROLE_RANK"));

        assertThat(refusal).isEqualTo(new InvitationRefusal(HttpStatus.FORBIDDEN, "ROLE_RANK", "No"));
    }

    @Test
    void theRefusalBecomesAnErrorWithItsStatusCodeAndMessage() {
        InvitationRefusedException refused = InvitationRefusal.ALREADY_STAFF.toException();

        assertThat(refused.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(refused.getMachineCode()).isEqualTo("STAFF_INVITE_ALREADY_STAFF");
        assertThat(refused.userMessage()).isEqualTo("Email is already associated with an existing user.");
        assertThat(refused.getRefusal()).isEqualTo(InvitationRefusal.ALREADY_STAFF);
    }

    @Test
    void everyRefusalCarriesAnErrorStatusAndACode() {
        List.of(InvitationRefusal.INVALID_EMAIL, InvitationRefusal.OWNER_EMAIL, InvitationRefusal.ALREADY_STAFF,
                InvitationRefusal.ALREADY_PENDING, InvitationRefusal.NOT_DELIVERED, InvitationRefusal.NONE_SENT)
            .forEach(refusal -> {
                assertThat(refusal.status().isError()).isTrue();
                assertThat(refusal.code()).isNotBlank();
            });
    }
}
