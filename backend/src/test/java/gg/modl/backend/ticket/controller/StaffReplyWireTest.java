package gg.modl.backend.ticket.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.protobuf.Descriptors.FieldDescriptor;
import gg.modl.proto.modl.v1.AddAppealReplyRequest;
import gg.modl.proto.modl.v1.AddReplyRequest;
import java.util.List;
import org.junit.jupiter.api.Test;

class StaffReplyWireTest {
    @Test
    void aStaffReplyCannotNameItsOwnReplyType() {
        assertThat(AddReplyRequest.getDescriptor().findFieldByName("type")).isNull();
        assertThat(AddAppealReplyRequest.getDescriptor().findFieldByName("type")).isNull();
    }

    @Test
    void aStaffReplyCannotNameItsAuthor() {
        assertThat(AddReplyRequest.getDescriptor().findFieldByName("name")).isNull();
    }

    @Test
    void anAppealReplyCarriesOnlyItsContentAndAttachments() {
        for (String ignored : List.of("name", "staff", "action", "avatar")) {
            assertThat(AddAppealReplyRequest.getDescriptor().findFieldByName(ignored)).isNull();
        }
        assertThat(AddAppealReplyRequest.getDescriptor().getFields())
            .extracting(FieldDescriptor::getName)
            .containsExactly("content", "attachments");
    }
}
