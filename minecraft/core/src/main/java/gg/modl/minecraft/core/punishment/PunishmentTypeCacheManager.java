package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.PunishmentTypeClassifier;
import gg.modl.minecraft.api.http.ModlHttpClient;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse.PunishmentTypeData;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class PunishmentTypeCacheManager {
    private volatile HeldTypes held = new HeldTypes(Collections.<PunishmentTypeData>emptyList());

    public void update(@Nullable List<PunishmentTypeData> allTypes) {
        if (allTypes != null) held = new HeldTypes(allTypes);
    }

    public List<PunishmentTypeData> types() {
        return held.all;
    }

    public List<PunishmentTypeData> configurableTypes() {
        return held.configurable;
    }

    public CompletableFuture<List<PunishmentTypeData>> load(ModlHttpClient httpClient) {
        List<PunishmentTypeData> known = types();
        if (!known.isEmpty()) return CompletableFuture.completedFuture(known);
        return httpClient.getPunishmentTypes().thenApply(PunishmentTypeCacheManager::answeredTypes);
    }

    public ChatText getNameByOrdinal(int ordinal, LocaleManager locale) {
        String name = held.namesByOrdinal.get(ordinal);
        return name != null ? ChatText.literal(name) : PunishmentKindText.ofOrdinal(locale, ordinal);
    }

    private static List<PunishmentTypeData> answeredTypes(PunishmentTypesResponse response) {
        if (!response.isSuccess()) {
            throw new IllegalStateException("The punishment types could not be loaded: status " + response.getStatus());
        }
        return new HeldTypes(response.getData()).all;
    }

    private static final class HeldTypes {
        private final List<PunishmentTypeData> all;
        private final List<PunishmentTypeData> configurable;
        private final Map<Integer, String> namesByOrdinal = new HashMap<>();

        private HeldTypes(List<PunishmentTypeData> types) {
            List<PunishmentTypeData> configurableTypes = new ArrayList<>();
            for (PunishmentTypeData type : types) {
                namesByOrdinal.put(type.getOrdinal(), type.getName());
                if (type.getOrdinal() > PunishmentTypeClassifier.ORDINAL_BLACKLIST) configurableTypes.add(type);
            }
            this.all = Collections.unmodifiableList(new ArrayList<>(types));
            this.configurable = Collections.unmodifiableList(configurableTypes);
        }
    }
}
