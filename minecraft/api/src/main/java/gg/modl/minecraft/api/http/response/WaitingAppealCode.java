package gg.modl.minecraft.api.http.response;

import lombok.ToString;
import lombok.Value;

@Value
public class WaitingAppealCode {
    String punishmentId;
    @ToString.Exclude
    String code;
}
