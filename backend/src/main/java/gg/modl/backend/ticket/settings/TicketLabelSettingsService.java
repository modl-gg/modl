package gg.modl.backend.ticket.settings;

import com.google.protobuf.Descriptors.Descriptor;
import gg.modl.backend.content.CappedText;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.proto.ProtoFieldRules;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.settings.service.VersionedSettingsSupport;
import gg.modl.backend.ticket.notification.TicketPanelInvalidation;
import gg.modl.backend.ticket.repository.TicketRepository;
import gg.modl.proto.modl.v1.PatchTicketLabelSettingsRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;

@Service
@Slf4j
public class TicketLabelSettingsService {
    static final String LABEL_INVALID = "TICKET_LABEL_INVALID";
    static final String LABEL_DUPLICATE = "TICKET_LABEL_DUPLICATE";
    private static final String LABELS = "labels";
    private static final Descriptor REQUEST = PatchTicketLabelSettingsRequest.getDescriptor();
    private static final Descriptor LABEL = REQUEST.findFieldByName(LABELS).getMessageType();
    static final int MAX_LABELS = ProtoFieldRules.maxItems(REQUEST, LABELS);
    static final int MAX_LABEL_ID_LENGTH = ProtoFieldRules.maxLength(LABEL, "id");
    static final int MAX_LABEL_NAME_LENGTH = ProtoFieldRules.maxLength(LABEL, "name");
    static final int MAX_LABEL_DESCRIPTION_LENGTH = ProtoFieldRules.maxLength(LABEL, "description");
    private static final String DEFAULT_LABEL_COLOR = "#6b7280";
    private static final String DERIVED_ID_SEED = "ticket-label:";
    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#([A-Fa-f0-9]{6}|[A-Fa-f0-9]{3})$");

    private final VersionedSettingsSupport<TicketLabelSettings> support;
    private final TicketRepository ticketRepository;
    private final TicketPanelInvalidation ticketPanelInvalidation;
    private final PanelActionAuditor auditor;

    public TicketLabelSettingsService(SettingsDocumentService settingsDocumentService, TicketRepository ticketRepository,
                                      TicketPanelInvalidation ticketPanelInvalidation, PanelActionAuditor auditor) {
        this.auditor = auditor;
        this.ticketRepository = ticketRepository;
        this.ticketPanelInvalidation = ticketPanelInvalidation;
        this.support = VersionedSettingsSupport.of(
            settingsDocumentService, SettingsType.TICKET_LABELS, this::mapToTicketLabelSettings,
            this::mapToTicketLabelSettings);
    }

    public TicketLabelSettings getTicketLabelSettings(Server server) {
        return support.get(server);
    }

    public VersionedSettings<TicketLabelSettings> getTicketLabelSettingsState(Server server) {
        return support.state(server);
    }

    public VersionedSettings<TicketLabelSettings> patchTicketLabelSettings(
        Server server,
        String actorEmail,
        long expectedVersion,
        @Nullable List<Label> labels
    ) {
        List<Label> requestedLabels = labels == null ? null : accepted(labels);
        return support.change(server, expectedVersion, data -> {
            if (requestedLabels != null) {
                data.put(LABELS, documentsOf(requestedLabels));
            }
            return data;
        }, write -> {
            retireChangedTags(server, write);
            if (!write.before().equals(write.after().data())) {
                auditor.recordStaffAction(server, actorEmail, "Changed the ticket labels");
            }
        }).after();
    }

    private void retireChangedTags(Server server, SettingsWrite<TicketLabelSettings> write) {
        TicketLabelChange change = TicketLabelChange.between(write.before().getLabels(), write.after().data().getLabels());
        if (!change.isEmpty()) {
            ticketRepository.retireTags(change.renamed(), change.removed());
            ticketPanelInvalidation.afterCommit(server);
        }
    }

    private static List<Label> accepted(List<Label> labels) {
        Set<String> names = new HashSet<>();
        Set<String> ids = new HashSet<>();
        List<Label> checked = new ArrayList<>(labels.size());
        for (Label label : labels) {
            Label normalized = normalized(label);
            if (!names.add(normalized.getName().toLowerCase(Locale.ROOT))) {
                throw new ValidationException("Two ticket labels are named " + normalized.getName(), LABEL_DUPLICATE);
            }
            if (!normalized.getId().isEmpty() && !ids.add(normalized.getId())) {
                throw invalid("Two ticket labels share the same id");
            }
            checked.add(normalized);
        }
        return withResolvedIds(checked);
    }

    private static Label normalized(Label label) {
        return label(trimmed(label.getId()), trimmed(label.getName()), trimmed(label.getColor()).toLowerCase(Locale.ROOT),
            trimmed(label.getDescription()));
    }

    private static ValidationException invalid(String message) {
        return new ValidationException(message, LABEL_INVALID);
    }

    private TicketLabelSettings mapToTicketLabelSettings(Map<String, Object> data) {
        Object rawLabels = data == null ? null : data.get(LABELS);
        if (!(rawLabels instanceof List<?> labelsList)) {
            return TicketLabelSettings.builder().labels(new ArrayList<>()).build();
        }

        Set<String> names = new HashSet<>();
        List<Label> labels = new ArrayList<>();
        for (Object rawLabel : labelsList) {
            if (labels.size() == MAX_LABELS) {
                break;
            }
            storedLabel(rawLabel)
                .filter(label -> names.add(label.getName().toLowerCase(Locale.ROOT)))
                .ifPresent(labels::add);
        }

        return TicketLabelSettings.builder()
            .labels(withResolvedIds(labels))
            .build();
    }

    private static Optional<Label> storedLabel(@Nullable Object rawLabel) {
        if (rawLabel == null) {
            return Optional.empty();
        }
        Map<String, Object> map;
        try {
            map = SettingsCodec.toDocument(rawLabel);
        } catch (JacksonException | IllegalArgumentException exception) {
            log.warn("Skipping malformed ticket label entry: {}", exception.getMessage());
            return Optional.empty();
        }
        if (map == null) {
            return Optional.empty();
        }
        String name = CappedText.of(trimmed(textOf(map, "name")), MAX_LABEL_NAME_LENGTH);
        if (name.isEmpty()) {
            return Optional.empty();
        }
        String color = trimmed(textOf(map, "color"));
        return Optional.of(label(
            CappedText.of(trimmed(textOf(map, "id")), MAX_LABEL_ID_LENGTH),
            name,
            HEX_COLOR_PATTERN.matcher(color).matches() ? color.toLowerCase(Locale.ROOT) : DEFAULT_LABEL_COLOR,
            CappedText.of(trimmed(textOf(map, "description")), MAX_LABEL_DESCRIPTION_LENGTH)));
    }

    private static List<Label> withResolvedIds(List<Label> labels) {
        Set<String> taken = new HashSet<>();
        List<Boolean> keepsId = new ArrayList<>(labels.size());
        for (Label label : labels) {
            keepsId.add(!label.getId().isEmpty() && taken.add(label.getId()));
        }
        List<Label> resolved = new ArrayList<>(labels.size());
        for (int index = 0; index < labels.size(); index++) {
            Label label = labels.get(index);
            String id = keepsId.get(index) ? label.getId() : derivedId(label.getName(), taken);
            resolved.add(Label.builder()
                .id(id)
                .name(label.getName())
                .color(label.getColor())
                .description(label.getDescription())
                .build());
        }
        return resolved;
    }

    private static String derivedId(String name, Set<String> taken) {
        String seed = DERIVED_ID_SEED + name.toLowerCase(Locale.ROOT);
        for (int attempt = 0; ; attempt++) {
            String candidate = attempt == 0 ? seed : seed + "#" + attempt;
            String id = UUID.nameUUIDFromBytes(candidate.getBytes(StandardCharsets.UTF_8)).toString();
            if (taken.add(id)) {
                return id;
            }
        }
    }

    private static Label label(String id, String name, String color, String description) {
        return Label.builder()
            .id(id)
            .name(name)
            .color(color)
            .description(description.isEmpty() ? null : description)
            .build();
    }

    private static List<Map<String, Object>> documentsOf(List<Label> labels) {
        List<Map<String, Object>> documents = new ArrayList<>(labels.size());
        for (Label label : labels) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", label.getId());
            map.put("name", label.getName());
            map.put("color", label.getColor());
            if (label.getDescription() != null) {
                map.put("description", label.getDescription());
            }
            documents.add(map);
        }
        return documents;
    }

    private static @Nullable String textOf(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value != null ? value.toString() : null;
    }

    private static String trimmed(@Nullable String value) {
        return value == null ? "" : value.trim();
    }
}
