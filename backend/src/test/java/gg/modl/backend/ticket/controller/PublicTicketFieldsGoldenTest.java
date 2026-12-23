package gg.modl.backend.ticket.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import gg.modl.proto.modl.v1.PublicTicketReply;
import gg.modl.proto.modl.v1.PublicTicketResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PublicTicketFieldsGoldenTest {
    private static final String GOLDEN = "/golden/public-ticket-fields.txt";

    @Test
    void publicTicketsCarryExactlyThePinnedFields() throws IOException {
        assertThat(reachableFields()).containsExactlyElementsOf(golden());
    }

    @Test
    void publicTicketsNeverCarryMediaOrTranscripts() {
        assertThat(reachableFields()).noneMatch(field -> {
            String lower = field.toLowerCase(Locale.ROOT);
            return lower.contains("media") || lower.contains("transcript") || lower.contains("voice") || lower.contains("replay");
        });
    }

    private static List<String> reachableFields() {
        List<String> fields = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        collect(PublicTicketResponse.getDescriptor(), fields, visited);
        collect(PublicTicketReply.getDescriptor(), fields, visited);
        return fields;
    }

    private static void collect(Descriptor descriptor, List<String> fields, Set<String> visited) {
        if (!visited.add(descriptor.getFullName())) {
            return;
        }
        for (FieldDescriptor field : descriptor.getFields()) {
            fields.add(descriptor.getName() + "." + field.getName());
        }
        for (FieldDescriptor field : descriptor.getFields()) {
            if (field.getJavaType() == FieldDescriptor.JavaType.MESSAGE) {
                collect(field.getMessageType(), fields, visited);
            }
        }
        for (Descriptor nested : descriptor.getNestedTypes()) {
            collect(nested, fields, visited);
        }
    }

    private static List<String> golden() throws IOException {
        try (InputStream stream = Objects.requireNonNull(PublicTicketFieldsGoldenTest.class.getResourceAsStream(GOLDEN))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.isBlank()).toList();
        }
    }
}
