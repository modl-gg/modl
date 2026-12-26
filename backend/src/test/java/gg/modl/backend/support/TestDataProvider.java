package gg.modl.backend.support;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.modl.backend.database.jooq.tables.records.PlayersRecord;
import gg.modl.backend.player.data.punishment.Punishment;
import java.util.ArrayList;
import java.util.List;

public final class TestDataProvider {
    private static final String DEFAULT_CATEGORY = "BAN";
    private static final int MAX_PLAYERS = 20;
    private static final String PUNISHMENT_TYPES_SETTINGS = "punishmentTypes";

    private static boolean initialized;
    private static List<PlayerInfo> players;
    private static PlayerInfo playerWithPunishments;
    private static List<PunishmentTypeInfo> punishmentTypes;

    private TestDataProvider() {}

    public static List<PlayerInfo> getPlayers() {
        initialize();
        return players;
    }

    public static PlayerInfo getPlayerWithPunishments() {
        initialize();
        return playerWithPunishments;
    }

    public static List<PunishmentTypeInfo> getPunishmentTypes() {
        initialize();
        return punishmentTypes;
    }

    public static PunishmentTypeInfo getPunishmentTypeForOfflinePlayers() {
        return getPunishmentTypes().stream()
            .filter(type -> type.ordinal() != Punishment.KICK_TYPE_ORDINAL)
            .findFirst()
            .orElseThrow();
    }

    private static synchronized void initialize() {
        if (initialized) {
            return;
        }
        load(TestDatabase.getInstance());
        initialized = true;
    }

    private static void load(TestDatabase database) {
        players = database.players(MAX_PLAYERS).stream().map(TestDataProvider::toPlayerInfo).toList();
        playerWithPunishments = database.anyPunishedPlayer().map(TestDataProvider::toPlayerInfo).orElseThrow();
        punishmentTypes = database.settingsJson(PUNISHMENT_TYPES_SETTINGS).map(TestDataProvider::toPunishmentTypes).orElseThrow();
    }

    private static PlayerInfo toPlayerInfo(PlayersRecord player) {
        return new PlayerInfo(player.getMinecraftUuid(), player.getUsername());
    }

    private static List<PunishmentTypeInfo> toPunishmentTypes(String json) {
        List<PunishmentTypeInfo> types = new ArrayList<>();
        for (JsonElement element : JsonParser.parseString(json).getAsJsonArray()) {
            JsonObject type = element.getAsJsonObject();
            String category = type.has("category") ? type.get("category").getAsString() : DEFAULT_CATEGORY;
            types.add(new PunishmentTypeInfo(type.get("ordinal").getAsInt(), type.get("name").getAsString(), category));
        }
        return List.copyOf(types);
    }

    public record PlayerInfo(String uuid, String username) {}

    public record PunishmentTypeInfo(int ordinal, String name, String category) {}
}
