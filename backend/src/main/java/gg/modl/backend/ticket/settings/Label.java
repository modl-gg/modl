package gg.modl.backend.ticket.settings;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Label {
    private String id;
    private String name;
    private String color;
    private @Nullable String description;
}
