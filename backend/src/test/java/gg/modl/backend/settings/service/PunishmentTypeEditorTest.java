package gg.modl.backend.settings.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.player.service.MuteRuleChangePublisher;
import gg.modl.backend.realtime.dispatch.RealtimeOutboundEvent;
import gg.modl.backend.settings.data.DurationDetail;
import gg.modl.backend.settings.data.OffenseLevelDurations;
import gg.modl.backend.settings.data.PunishmentDurations;
import gg.modl.backend.settings.data.PunishmentPoints;
import gg.modl.backend.settings.data.PunishmentType;
import gg.modl.backend.settings.data.VoiceScope;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PunishmentTypeEditorTest {
    private static final int CHAT_ABUSE = 6;
    private static final int MANUAL_BAN = 2;
    private static final int TARGETING = 8;

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private PunishmentTypeCatalog catalog;
    private PunishmentTypeEditor editor;
    private final MuteRuleChangePublisher muteRuleChanges = mock(MuteRuleChangePublisher.class);

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        catalog = kit.catalog();
        editor = new PunishmentTypeEditor(catalog, kit.timestamps(), kit.unitOfWork(), mock(AIModerationSettingsService.class), muteRuleChanges);
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void aVoiceScopeChangeResyncsThePlayersAndSurvivesALaterSave() {
        PunishmentType chatAbuse = catalog.snapshot().types().stream()
            .filter(type -> type.getOrdinal() == CHAT_ABUSE).findFirst().orElseThrow();

        PunishmentType saved = editor.updatePunishmentType(kit.server(), CHAT_ABUSE,
            chatAbuse.toBuilder().voiceScope(VoiceScope.VOICE).build());
        verify(muteRuleChanges, atLeastOnce()).afterCommit(any());
        clearInvocations(muteRuleChanges);
        PunishmentType resaved = editor.updatePunishmentType(kit.server(), CHAT_ABUSE,
            saved.toBuilder().voiceScope(null).staffDescription("Changed").build());

        assertThat(saved.voiceScope()).isEqualTo(VoiceScope.VOICE);
        assertThat(resaved.voiceScope()).isEqualTo(VoiceScope.VOICE);
        verify(muteRuleChanges, never()).afterCommit(any());
    }

    @Test
    void typesThatNeverMuteKeepNoVoiceScope() {
        PunishmentType saved = editor.updatePunishmentType(kit.server(), MANUAL_BAN,
            custom("Manual Ban").toBuilder().voiceScope(VoiceScope.VOICE).build());

        assertThat(saved.getVoiceScope()).isNull();
        verify(muteRuleChanges, never()).afterCommit(any());
    }

    @Test
    void aRetriedCreateAddsTheTypeOnceAndPublishesOnce() {
        editor.createPunishmentType(kit.server(), custom("Griefing"));

        assertThat(catalog.snapshot().types()).extracting(PunishmentType::getName).containsOnlyOnce("Griefing");
        assertThat(catalog.snapshot().deletedByOrdinal()).isEmpty();
        verify(kit.dispatcher(), times(1)).publish(any(RealtimeOutboundEvent.class));
        assertThat(kit.server().getPunishmentTypesUpdatedAt()).isNotNull();
    }

    @Test
    void aRenameKeepsTheOrdinalThatItsApplyPermissionIsKeyedBy() {
        int ordinal = editor.createPunishmentType(kit.server(), custom("Griefing")).getOrdinal();

        PunishmentType renamed = editor.updatePunishmentType(kit.server(), ordinal, custom("Vandalism"));

        assertThat(renamed.getOrdinal()).isEqualTo(ordinal);
        assertThat(kit.catalog().snapshot().nameOf(ordinal)).isEqualTo("Vandalism");
        assertThat(kit.server().getStaffPermissionsUpdatedAt()).isNull();
    }

    @Test
    void aTypeCannotTakeTheNameOfAnotherTypeInAnySpelling() {
        int ordinal = editor.createPunishmentType(kit.server(), custom("Griefing")).getOrdinal();

        for (String taken : new String[] {"Blacklist", "blacklist", "manual-ban", "MANUAL  BAN", " Chat_Abuse "}) {
            assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), ordinal, custom(taken)))
                .as(taken).isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> editor.createPunishmentType(kit.server(), custom(taken)))
                .as(taken).isInstanceOf(ConflictException.class);
        }
        assertThat(kit.catalog().snapshot().nameOf(ordinal)).isEqualTo("Griefing");
        assertThat(editor.updatePunishmentType(kit.server(), ordinal, custom("griefing")).getName()).isEqualTo("griefing");
    }

    @Test
    void aBlankNameKeepsTheCurrentName() {
        int ordinal = editor.createPunishmentType(kit.server(), custom("Griefing")).getOrdinal();

        PunishmentType saved = editor.updatePunishmentType(kit.server(), ordinal, custom(" "));

        assertThat(saved.getName()).isEqualTo("Griefing");
    }

    @Test
    void aBuiltInTypeKeepsItsNameAndCategory() {
        PunishmentType saved = editor.updatePunishmentType(kit.server(), MANUAL_BAN,
            custom("Not a ban").toBuilder().staffDescription("Changed").build());

        assertThat(saved.getName()).isEqualTo("Manual Ban");
        assertThat(saved.getCategory()).isEqualTo("Administrative");
        assertThat(saved.getStaffDescription()).isEqualTo("Changed");
    }

    @Test
    void kickBlacklistAndCoreTypesCannotBeReconfiguredOrDeleted() {
        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), 0, custom("Kick")))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentTypeEditor.NOT_CONFIGURABLE));
        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), 5, custom("Blacklist")))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentTypeEditor.NOT_CONFIGURABLE));
        assertThatThrownBy(() -> editor.deletePunishmentType(kit.server(), MANUAL_BAN))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentTypeEditor.CORE_NOT_DELETABLE));
    }

    @Test
    void updatingAMissingTypeIsNotReportedAsSaved() {
        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), 99, custom("Ghost")))
            .isInstanceOfSatisfying(ResourceNotFoundException.class,
                missing -> assertThat(missing.getMachineCode()).isEqualTo(PunishmentTypeEditor.NOT_FOUND));
        assertThat(kit.settingsRepository().find(PunishmentTypeCatalog.TYPES_SETTINGS_TYPE)).isEmpty();
    }

    @Test
    void aCustomTypeIsEitherSocialOrGameplay() {
        for (String category : new String[] {"Administrative", "Urban conduct", "Kickback", ""}) {
            assertThatThrownBy(() -> editor.createPunishmentType(kit.server(), custom("Griefing").toBuilder().category(category).build()))
                .as(category)
                .isInstanceOfSatisfying(ValidationException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentTypeEditor.CATEGORY_INVALID));
        }
        int ordinal = editor.createPunishmentType(kit.server(), custom("Griefing").toBuilder().category("social").build()).getOrdinal();

        assertThat(kit.catalog().snapshot().find(ordinal).map(PunishmentType::getCategory)).contains("Social");
        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), ordinal,
            custom("Griefing").toBuilder().category("Ban").build()))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentTypeEditor.CATEGORY_INVALID));
        assertThat(kit.catalog().snapshot().find(ordinal).map(PunishmentType::getCategory)).contains("Social");
    }

    @Test
    void aMuteOrBanWithoutALengthIsRefusedAndTheStoredDurationsStay() {
        PunishmentType before = kit.catalog().snapshot().find(TARGETING).orElseThrow();

        for (DurationDetail refused : new DurationDetail[] {
            new DurationDetail(0, "days", "mute"),
            new DurationDetail(0, "hours", "ban"),
            new DurationDetail(3, "", "ban"),
            new DurationDetail(3, "days", ""),
        }) {
            assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), TARGETING, withLowFirst(before, refused)))
                .as(refused.toString())
                .isInstanceOfSatisfying(ValidationException.class,
                    invalid -> assertThat(invalid.getMachineCode()).isEqualTo(PunishmentTypeEditor.DURATION_INVALID));
            assertThatThrownBy(() -> editor.createPunishmentType(kit.server(), withLowFirst(custom("Griefing"), refused)))
                .as(refused.toString())
                .isInstanceOfSatisfying(ValidationException.class,
                    invalid -> assertThat(invalid.getMachineCode()).isEqualTo(PunishmentTypeEditor.DURATION_INVALID));
        }
        assertThat(kit.catalog().snapshot().find(TARGETING)).contains(before);
        assertThat(kit.catalog().snapshot().types()).extracting(PunishmentType::getName).doesNotContain("Griefing");
    }

    @Test
    void permanentKindsAndPositiveLengthsAreSaved() {
        PunishmentType before = kit.catalog().snapshot().find(TARGETING).orElseThrow();

        PunishmentType permanent = editor.updatePunishmentType(kit.server(), TARGETING,
            withLowFirst(before, new DurationDetail(0, "days", "permanent mute")));
        PunishmentType oneHour = editor.updatePunishmentType(kit.server(), TARGETING,
            withLowFirst(before, new DurationDetail(1, "hours", "ban")));

        assertThat(permanent.getDurationDetail("low", "first")).isEqualTo(new DurationDetail(0, "days", "permanent mute"));
        assertThat(oneHour.getDurationDetail("low", "first")).isEqualTo(new DurationDetail(1, "hours", "ban"));
    }

    @Test
    void onlyTheDurationsInEffectMustHaveALength() {
        PunishmentType before = kit.catalog().snapshot().find(TARGETING).orElseThrow();
        DurationDetail unset = new DurationDetail(0, "hours", "mute");

        PunishmentType singleSeverity = editor.updatePunishmentType(kit.server(), TARGETING, withLowFirst(before, unset).toBuilder()
            .singleSeverityPunishment(true)
            .singleSeverityDurations(new OffenseLevelDurations(
                new DurationDetail(1, "days", "mute"), new DurationDetail(3, "days", "mute"), new DurationDetail(7, "days", "ban")))
            .build());
        PunishmentType untilNameChange = editor.updatePunishmentType(kit.server(), TARGETING, withLowFirst(before, unset).toBuilder()
            .singleSeverityPunishment(false)
            .permanentUntilUsernameChange(true)
            .build());

        assertThat(singleSeverity.isSingleSeverityPunishment()).isTrue();
        assertThat(untilNameChange.restrictsIdentity()).isTrue();
        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), TARGETING, before.toBuilder()
            .singleSeverityPunishment(true)
            .permanentUntilUsernameChange(false)
            .singleSeverityDurations(new OffenseLevelDurations(unset, unset, unset))
            .build()))
            .isInstanceOfSatisfying(ValidationException.class,
                invalid -> assertThat(invalid.getMachineCode()).isEqualTo(PunishmentTypeEditor.DURATION_INVALID));
    }

    @Test
    void aPartialUpdateOfACustomTypeKeepsEverythingItLeavesOut() {
        PunishmentType created = editor.createPunishmentType(kit.server(), configured("Griefing"));

        PunishmentType saved = editor.updatePunishmentType(kit.server(), created.getOrdinal(),
            PunishmentType.builder().playerDescription("Changed").build());

        assertThat(saved).isEqualTo(created.toBuilder().playerDescription("Changed").build());
        assertThat(kit.catalog().snapshot().find(created.getOrdinal())).contains(saved);
    }

    @Test
    void aPartialUpdateOfABuiltInTypeKeepsEverythingItLeavesOut() {
        PunishmentType before = kit.catalog().snapshot().find(MANUAL_BAN).orElseThrow();

        PunishmentType saved = editor.updatePunishmentType(kit.server(), MANUAL_BAN,
            PunishmentType.builder().staffDescription("Changed").build());

        assertThat(saved).isEqualTo(before.toBuilder().staffDescription("Changed").build());
    }

    @Test
    void anEmptyDescriptionAndASwitchTurnedOffAreSaved() {
        PunishmentType created = editor.createPunishmentType(kit.server(), configured("Griefing"));

        PunishmentType saved = editor.updatePunishmentType(kit.server(), created.getOrdinal(),
            PunishmentType.builder().staffDescription("").canBeAltBlocking(false).build());

        assertThat(saved).isEqualTo(created.toBuilder().staffDescription("").canBeAltBlocking(false).build());
    }

    @Test
    void aPartialUpdateThatPutsStoredDurationsInEffectChecksTheirLength() {
        DurationDetail unset = new DurationDetail(0, "hours", "mute");
        PunishmentType created = editor.createPunishmentType(kit.server(), configured("Griefing").toBuilder()
            .singleSeverityDurations(new OffenseLevelDurations(unset, unset, unset))
            .build());

        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), created.getOrdinal(),
            PunishmentType.builder().singleSeverityPunishment(true).build()))
            .isInstanceOfSatisfying(ValidationException.class,
                invalid -> assertThat(invalid.getMachineCode()).isEqualTo(PunishmentTypeEditor.DURATION_INVALID));
    }

    @Test
    void deletingTwiceReportsTheSecondAsMissing() {
        assertThat(editor.deletePunishmentType(kit.server(), CHAT_ABUSE)).isTrue();
        assertThat(editor.deletePunishmentType(kit.server(), CHAT_ABUSE)).isFalse();
    }

    private static PunishmentType custom(String name) {
        return PunishmentType.builder().name(name).category("Gameplay").build();
    }

    private static PunishmentType configured(String name) {
        return withLowFirst(custom(name), new DurationDetail(1, "hours", "mute")).toBuilder()
            .staffDescription("For staff")
            .playerDescription("For players")
            .points(new PunishmentPoints(1, 2, 3))
            .customPoints(4)
            .canBeAltBlocking(true)
            .canBeStatWiping(true)
            .appealable(true)
            .voiceScope(VoiceScope.VOICE)
            .build();
    }

    private static PunishmentType withLowFirst(PunishmentType type, DurationDetail lowFirst) {
        DurationDetail sevenDays = new DurationDetail(7, "days", "ban");
        OffenseLevelDurations others = new OffenseLevelDurations(sevenDays, sevenDays, sevenDays);
        return type.toBuilder()
            .durations(new PunishmentDurations(new OffenseLevelDurations(lowFirst, sevenDays, sevenDays), others, others))
            .build();
    }
}
