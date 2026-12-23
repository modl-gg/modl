package gg.modl.backend.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.buf.validate.FieldRules;
import com.buf.validate.ValidateProto;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Descriptors.FileDescriptor;
import gg.modl.backend.infrastructure.validation.RegExpConstants;
import gg.modl.proto.modl.v1.PlayerPanelProto;
import gg.modl.proto.modl.v1.PlayerProto;
import gg.modl.proto.modl.v1.PunishmentPanelProto;
import gg.modl.proto.modl.v1.PunishmentProto;
import gg.modl.proto.modl.v1.RealtimeProto;
import gg.modl.proto.modl.v1.TicketPanelProto;
import gg.modl.proto.modl.v1.TicketProto;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlayerNameRuleContractTest {
    private static final Pattern NAME = Pattern.compile(RegExpConstants.MINECRAFT_USERNAME);
    private static final int MAX_PLAYER_NAME_LENGTH = 16;
    private static final List<FileDescriptor> SCANNED_FILES = List.of(PlayerProto.getDescriptor(), PlayerPanelProto.getDescriptor(),
        TicketProto.getDescriptor(), TicketPanelProto.getDescriptor(), RealtimeProto.getDescriptor(), PunishmentProto.getDescriptor(),
        PunishmentPanelProto.getDescriptor());
    private static final Set<String> NON_PLAYER_NAME_FIELDS = Set.of("server_name", "member_name", "issuer_name", "file_name");
    private static final Set<String> BOUNDED_NAMES_WITHOUT_THE_RULE = Set.of("CreateTicketRequest.creator_name");

    @Test
    void everyPlayerNameFieldAClientSendsUsesTheOneSharedRule() {
        Map<String, FieldRules> nameFields = playerNameFields(requestMessages());

        assertThat(nameFields.keySet()).contains(
            "PlayerLoginRequest.username",
            "ChatLogEntry.username",
            "CommandLogEntry.username",
            "MinecraftCreateTicketRequest.creator_name",
            "MinecraftCreateTicketRequest.reported_player_name",
            "MinecraftClaimTicketRequest.player_name",
            "PardonPlayerRequest.player_name",
            "CreateTicketRequest.reported_player_name",
            "ReplayCaptureRequest.target_name");
        nameFields.forEach((field, rules) -> {
            if (!BOUNDED_NAMES_WITHOUT_THE_RULE.contains(field)) {
                assertThat(rules.getString().getPattern()).as(field).isEqualTo(RegExpConstants.MINECRAFT_USERNAME);
            }
        });
    }

    @Test
    void nameFieldsOutsideTheRuleAreBoundedToTheLongestPlayerName() {
        Map<String, FieldRules> nameFields = playerNameFields(requestMessages());

        assertThat(nameFields.keySet()).containsAll(BOUNDED_NAMES_WITHOUT_THE_RULE);
        for (String field : BOUNDED_NAMES_WITHOUT_THE_RULE) {
            assertThat(nameFields.get(field).getString().getMaxLen()).as(field).isEqualTo(MAX_PLAYER_NAME_LENGTH);
        }
    }

    @Test
    void everyNameFieldWithAPatternUsesTheOneSharedRule() {
        List<Descriptor> allMessages = new ArrayList<>();
        for (FileDescriptor file : SCANNED_FILES) {
            file.getMessageTypes().forEach(message -> addWithNested(message, allMessages));
        }

        playerNameFields(allMessages).forEach((field, rules) -> {
            String pattern = rules.getString().getPattern();
            if (!pattern.isEmpty()) {
                assertThat(pattern).as(field).isEqualTo(RegExpConstants.MINECRAFT_USERNAME);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"Steve", "a", "Notch_123", ".BedrockPlayer", "*Bedrock", "+Bedrock", ".A23456789012345"})
    void javaAndBedrockNamesAreAccepted(String name) {
        assertThat(NAME.matcher(name).matches()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ".", "..Steve", "Steve.", "St eve", "Steve;op me", "@a", "Steve\n", "A2345678901234567",
        ".A234567890123456", "-Steve", "Ste\"ve", "Steve'", "Steve&", "Steve|"})
    void namesUnsafeForAConsoleCommandAreRefused(String name) {
        assertThat(NAME.matcher(name).matches()).isFalse();
    }

    private static List<Descriptor> requestMessages() {
        Map<String, Descriptor> reachable = new LinkedHashMap<>();
        ArrayDeque<Descriptor> pending = new ArrayDeque<>();
        for (FileDescriptor file : SCANNED_FILES) {
            List<Descriptor> messages = new ArrayList<>();
            file.getMessageTypes().forEach(message -> addWithNested(message, messages));
            messages.stream().filter(message -> message.getName().endsWith("Request")).forEach(pending::add);
        }
        while (!pending.isEmpty()) {
            Descriptor message = pending.poll();
            if (reachable.putIfAbsent(message.getFullName(), message) != null) {
                continue;
            }
            for (FieldDescriptor field : message.getFields()) {
                if (field.getJavaType() == FieldDescriptor.JavaType.MESSAGE) {
                    pending.add(field.getMessageType());
                }
            }
        }
        return new ArrayList<>(reachable.values());
    }

    private static void addWithNested(Descriptor message, List<Descriptor> messages) {
        messages.add(message);
        message.getNestedTypes().forEach(nested -> addWithNested(nested, messages));
    }

    private static Map<String, FieldRules> playerNameFields(List<Descriptor> messages) {
        Map<String, FieldRules> nameFields = new TreeMap<>();
        for (Descriptor message : messages) {
            for (FieldDescriptor field : message.getFields()) {
                if (field.getType() == FieldDescriptor.Type.STRING && isPlayerName(field.getName())) {
                    nameFields.put(message.getName() + "." + field.getName(), field.getOptions().getExtension(ValidateProto.field));
                }
            }
        }
        return nameFields;
    }

    private static boolean isPlayerName(String fieldName) {
        return (fieldName.equals("username") || fieldName.endsWith("_name")) && !NON_PLAYER_NAME_FIELDS.contains(fieldName);
    }
}
