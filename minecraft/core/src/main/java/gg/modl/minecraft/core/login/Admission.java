package gg.modl.minecraft.core.login;

import gg.modl.minecraft.api.http.request.PlayerLoginRequest;
import gg.modl.minecraft.api.http.response.ActivePunishments;
import lombok.Value;

@Value
public class Admission {
    PlayerLoginRequest request;
    ActivePunishments punishments;
    long firstSeenAt;
}
