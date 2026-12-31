package gg.modl.minecraft.core.login;

import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.api.http.response.ActivePunishments;
import gg.modl.minecraft.api.http.response.WaitingAppealCode;
import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.List;

@Value
public class Admission {
    PlayerLoginRequest request;
    ActivePunishments punishments;
    @Nullable Long firstSeenAt;
    List<WaitingAppealCode> appealCodes;
}
