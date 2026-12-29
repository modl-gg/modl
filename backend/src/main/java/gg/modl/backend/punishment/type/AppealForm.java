package gg.modl.backend.punishment.type;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppealForm {
    @Builder.Default
    private List<AppealFormField> fields = new ArrayList<>();
    @Builder.Default
    private List<AppealFormSection> sections = new ArrayList<>();
}
