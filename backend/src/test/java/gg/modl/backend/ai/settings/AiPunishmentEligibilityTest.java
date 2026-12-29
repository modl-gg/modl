package gg.modl.backend.ai.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.ai.settings.AIModerationSettings.AIPunishmentConfig;
import gg.modl.backend.punishment.type.DefaultPunishmentTypes;
import gg.modl.backend.punishment.type.PunishmentType;
import gg.modl.backend.support.TestServers;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import gg.modl.backend.punishment.type.PunishmentTypeService;

class AiPunishmentEligibilityTest {
    private final Server server = TestServers.server("server", "admin@example.com");
    private final PunishmentTypeService types = mock(PunishmentTypeService.class);
    private final AiPunishmentEligibility eligibility = new AiPunishmentEligibility(types);

    @BeforeEach
    void defaultPunishmentTypes() {
        when(types.getPunishmentTypeByOrdinal(eq(server), anyInt())).thenAnswer(invocation -> DefaultPunishmentTypes.getAll().stream()
            .filter(type -> type.getOrdinal() == (int) invocation.getArgument(1))
            .findFirst());
    }

    @Test
    void savingAnEnabledManualOrIdentityRestrictedTypeIsRefusedWithAMachineCode() {
        for (String ordinal : new String[] {"2", "10", "999", "not-a-number"}) {
            assertThatThrownBy(() -> eligibility.requireEligible(server, null, Map.of(ordinal, config(ordinal, true))))
                .isInstanceOf(ValidationException.class)
                .extracting("machineCode")
                .isEqualTo(AiPunishmentEligibility.INELIGIBLE);
        }
    }

    @Test
    void savingADisabledIneligibleTypeOrAnEligibleTypeIsAccepted() {
        assertThatCode(() -> eligibility.requireEligible(server, Map.of(), Map.of("2", config("2", false), "6", config("6", true))))
            .doesNotThrowAnyException();
        assertThatCode(() -> eligibility.requireEligible(server, null, null)).doesNotThrowAnyException();
    }

    @Test
    void anIneligibleTypeThatWasAlreadyEnabledDoesNotBlockTheSaveButEnablingItIsRefused() {
        Map<String, AIPunishmentConfig> enabledBefore = Map.of("6", config("6", true), "10", config("10", true));
        Map<String, AIPunishmentConfig> disabledBefore = Map.of("6", config("6", true), "10", config("10", false));

        assertThatCode(() -> eligibility.requireEligible(server, enabledBefore, enabledBefore)).doesNotThrowAnyException();
        assertThatThrownBy(() -> eligibility.requireEligible(server, disabledBefore, enabledBefore))
            .isInstanceOf(ValidationException.class)
            .extracting("machineCode")
            .isEqualTo(AiPunishmentEligibility.INELIGIBLE);
    }

    @Test
    void onlyEnabledEligibleTypesAreOfferedToTheModel() {
        Map<String, AIPunishmentConfig> configs = new LinkedHashMap<>();
        configs.put("2", config("2", true));
        configs.put("6", config("6", true));
        configs.put("7", config("7", false));
        AIModerationSettings settings = AIModerationSettings.builder().enableAIReview(true).aiPunishmentConfigs(configs).build();

        assertThat(eligibility.offered(server, settings)).extracting(AIPunishmentConfig::getId).containsExactly("6");
        assertThat(eligibility.accepts(server, settings, 6, "severe")).isTrue();
        assertThat(eligibility.accepts(server, settings, 2, "severe")).isFalse();
        assertThat(eligibility.accepts(server, settings, 7, "severe")).isFalse();
    }

    @Test
    void aTypeThatIsOfferedIsAlsoAcceptedForTheSameOrdinal() {
        Map<String, AIPunishmentConfig> configs = new LinkedHashMap<>();
        configs.put("6", config("6", true));
        configs.put("06", config("06", true));
        AIModerationSettings settings = AIModerationSettings.builder().enableAIReview(true).aiPunishmentConfigs(configs).build();

        assertThat(eligibility.offered(server, settings)).extracting(AIPunishmentConfig::getId).containsExactly("6");
        assertThat(eligibility.offered(server, settings)).allSatisfy(offered ->
            assertThat(eligibility.accepts(server, settings, Integer.parseInt(offered.getId()), "severe")).isTrue());
    }

    @Test
    void aRenamedTypeIsOfferedAndShownUnderItsNewNameAndAMissingOneKeepsTheStoredName() {
        PunishmentType renamed = DefaultPunishmentTypes.getAll().stream().filter(type -> type.getOrdinal() == 6).findFirst().orElseThrow()
            .toBuilder().name("Rude Chat").build();
        when(types.getPunishmentTypeByOrdinal(server, 6)).thenReturn(Optional.of(renamed));
        Map<String, AIPunishmentConfig> configs = Map.of("6", config("6", true), "99", config("99", true));
        AIModerationSettings settings = AIModerationSettings.builder().enableAIReview(true).aiPunishmentConfigs(configs).build();

        assertThat(eligibility.offered(server, settings)).extracting(AIPunishmentConfig::getName).containsExactly("Rude Chat");
        assertThat(eligibility.named(server, configs)).hasEntrySatisfying("6", config -> assertThat(config.getName()).isEqualTo("Rude Chat"))
            .hasEntrySatisfying("99", config -> assertThat(config.getName()).isEqualTo("Type 99"));
    }

    private static AIPunishmentConfig config(String id, boolean enabled) {
        return AIPunishmentConfig.builder().id(id).name("Type " + id).aiDescription("about " + id).enabled(enabled).build();
    }
}
