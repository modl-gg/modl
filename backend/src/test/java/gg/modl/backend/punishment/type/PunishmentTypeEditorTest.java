package gg.modl.backend.punishment.type;

import static gg.modl.backend.support.PunishmentTypeSamples.withEveryLength;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.infrastructure.exception.ConflictException;
import gg.modl.backend.infrastructure.exception.ResourceNotFoundException;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.punishment.enforcement.MuteRuleChangePublisher;
import gg.modl.backend.realtime.dispatch.RealtimeOutboundEvent;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.support.CommittedAudits;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PunishmentTypeEditorTest {
    private static final String ACTOR = "owner@example.com";
    private static final int CHAT_ABUSE = 6;
    private static final int MANUAL_BAN = 2;
    private static final int TARGETING = 8;

    @TempDir
    Path dataDirectory;

    private InstanceTestKit kit;
    private PunishmentTypeCatalog catalog;
    private PunishmentTypeEditor editor;
    private CommittedAudits audits;
    private final MuteRuleChangePublisher muteRuleChanges = mock(MuteRuleChangePublisher.class);
    private final PermissionService permissions = mock(PermissionService.class);

    @BeforeEach
    void setUp() {
        kit = InstanceTestKit.startWithInjectedRetries(dataDirectory);
        catalog = kit.catalog();
        audits = CommittedAudits.in(kit.unitOfWork());
        editor = new PunishmentTypeEditor(catalog, kit.timestamps(), kit.unitOfWork(), mock(AIModerationSettingsService.class),
            muteRuleChanges, permissions, audits.auditor());
    }

    @AfterEach
    void tearDown() {
        kit.close();
    }

    @Test
    void aVoiceScopeChangeResyncsThePlayersAndSurvivesALaterSave() {
        PunishmentType chatAbuse = catalog.snapshot().types().stream()
            .filter(type -> type.getOrdinal() == CHAT_ABUSE).findFirst().orElseThrow();

        PunishmentType saved = editor.updatePunishmentType(kit.server(), ACTOR, CHAT_ABUSE,
            chatAbuse.toBuilder().voiceScope(VoiceScope.VOICE).build());
        verify(muteRuleChanges, atLeastOnce()).afterCommit(any());
        clearInvocations(muteRuleChanges);
        PunishmentType resaved = editor.updatePunishmentType(kit.server(), ACTOR, CHAT_ABUSE,
            saved.toBuilder().voiceScope(null).staffDescription("Changed").build());

        assertThat(saved.voiceScope()).isEqualTo(VoiceScope.VOICE);
        assertThat(resaved.voiceScope()).isEqualTo(VoiceScope.VOICE);
        verify(muteRuleChanges, never()).afterCommit(any());
    }

    @Test
    void typesThatNeverMuteKeepNoVoiceScope() {
        PunishmentType saved = editor.updatePunishmentType(kit.server(), ACTOR, MANUAL_BAN,
            custom("Manual Ban").toBuilder().voiceScope(VoiceScope.VOICE).build());

        assertThat(saved.getVoiceScope()).isNull();
        verify(muteRuleChanges, never()).afterCommit(any());
    }

    @Test
    void aRetriedCreateAddsTheTypeOnceAndPublishesOnce() {
        editor.createPunishmentType(kit.server(), ACTOR, custom("Griefing"));

        assertThat(catalog.snapshot().types()).extracting(PunishmentType::getName).containsOnlyOnce("Griefing");
        assertThat(catalog.snapshot().deletedByOrdinal()).isEmpty();
        verify(kit.dispatcher(), times(1)).publish(any(RealtimeOutboundEvent.class));
        assertThat(kit.server().getPunishmentTypesUpdatedAt()).isNotNull();
    }

    @Test
    void aRenameKeepsTheOrdinalThatItsApplyPermissionIsKeyedBy() {
        int ordinal = editor.createPunishmentType(kit.server(), ACTOR, custom("Griefing")).getOrdinal();

        PunishmentType renamed = editor.updatePunishmentType(kit.server(), ACTOR, ordinal, custom("Vandalism"));

        assertThat(renamed.getOrdinal()).isEqualTo(ordinal);
        assertThat(kit.catalog().snapshot().nameOf(ordinal)).isEqualTo("Vandalism");
        assertThat(kit.server().getStaffPermissionsUpdatedAt()).isNull();
    }

    @Test
    void aTypeCannotTakeTheNameOfAnotherTypeInAnySpelling() {
        int ordinal = editor.createPunishmentType(kit.server(), ACTOR, custom("Griefing")).getOrdinal();

        for (String taken : new String[] {"Blacklist", "blacklist", "manual-ban", "MANUAL  BAN", " Chat_Abuse "}) {
            assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), ACTOR, ordinal, custom(taken)))
                .as(taken).isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> editor.createPunishmentType(kit.server(), ACTOR, custom(taken)))
                .as(taken).isInstanceOf(ConflictException.class);
        }
        assertThat(kit.catalog().snapshot().nameOf(ordinal)).isEqualTo("Griefing");
        assertThat(editor.updatePunishmentType(kit.server(), ACTOR, ordinal, custom("griefing")).getName()).isEqualTo("griefing");
    }

    @Test
    void aBlankNameKeepsTheCurrentName() {
        int ordinal = editor.createPunishmentType(kit.server(), ACTOR, custom("Griefing")).getOrdinal();

        PunishmentType saved = editor.updatePunishmentType(kit.server(), ACTOR, ordinal, custom(" "));

        assertThat(saved.getName()).isEqualTo("Griefing");
    }

    @Test
    void aBuiltInTypeKeepsItsNameAndCategory() {
        PunishmentType saved = editor.updatePunishmentType(kit.server(), ACTOR, MANUAL_BAN,
            custom("Not a ban").toBuilder().staffDescription("Changed").build());

        assertThat(saved.getName()).isEqualTo("Manual Ban");
        assertThat(saved.getCategory()).isEqualTo("Administrative");
        assertThat(saved.getStaffDescription()).isEqualTo("Changed");
    }

    @Test
    void kickBlacklistAndCoreTypesCannotBeReconfiguredOrDeleted() {
        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), ACTOR, 0, custom("Kick")))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentTypeEditor.NOT_CONFIGURABLE));
        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), ACTOR, 5, custom("Blacklist")))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentTypeEditor.NOT_CONFIGURABLE));
        assertThatThrownBy(() -> editor.deletePunishmentType(kit.server(), ACTOR, MANUAL_BAN))
            .isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentTypeEditor.CORE_NOT_DELETABLE));
    }

    @Test
    void updatingAMissingTypeIsNotReportedAsSaved() {
        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), ACTOR, 99, custom("Ghost")))
            .isInstanceOfSatisfying(ResourceNotFoundException.class,
                missing -> assertThat(missing.getMachineCode()).isEqualTo(PunishmentTypeEditor.NOT_FOUND));
        assertThat(kit.settingsRepository().find(PunishmentTypeCatalog.TYPES_SETTINGS_TYPE)).isEmpty();
    }

    @Test
    void aCustomTypeIsEitherSocialOrGameplay() {
        for (String category : new String[] {"Administrative", "Urban conduct", "Kickback", ""}) {
            assertThatThrownBy(() -> editor.createPunishmentType(kit.server(), ACTOR, custom("Griefing").toBuilder().category(category).build()))
                .as(category)
                .isInstanceOfSatisfying(ValidationException.class,
                    refused -> assertThat(refused.getMachineCode()).isEqualTo(PunishmentTypeEditor.CATEGORY_INVALID));
        }
        int ordinal = editor.createPunishmentType(kit.server(), ACTOR, custom("Griefing").toBuilder().category("social").build()).getOrdinal();

        assertThat(kit.catalog().snapshot().find(ordinal).map(PunishmentType::getCategory)).contains("Social");
        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), ACTOR, ordinal,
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
            assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), ACTOR, TARGETING, withLowFirst(before, refused)))
                .as(refused.toString())
                .isInstanceOfSatisfying(ValidationException.class,
                    invalid -> assertThat(invalid.getMachineCode()).isEqualTo(PunishmentTypeEditor.DURATION_INVALID));
            assertThatThrownBy(() -> editor.createPunishmentType(kit.server(), ACTOR, withLowFirst(custom("Griefing"), refused)))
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

        PunishmentType permanent = editor.updatePunishmentType(kit.server(), ACTOR, TARGETING,
            withLowFirst(before, new DurationDetail(0, "days", "permanent mute")));
        PunishmentType oneHour = editor.updatePunishmentType(kit.server(), ACTOR, TARGETING,
            withLowFirst(before, new DurationDetail(1, "hours", "ban")));

        assertThat(permanent.getDurationDetail("low", "first")).isEqualTo(new DurationDetail(0, "days", "permanent mute"));
        assertThat(oneHour.getDurationDetail("low", "first")).isEqualTo(new DurationDetail(1, "hours", "ban"));
    }

    @Test
    void onlyTheDurationsInEffectMustHaveALength() {
        PunishmentType before = kit.catalog().snapshot().find(TARGETING).orElseThrow();
        DurationDetail unset = new DurationDetail(0, "hours", "mute");

        PunishmentType singleSeverity = editor.updatePunishmentType(kit.server(), ACTOR, TARGETING, withLowFirst(before, unset).toBuilder()
            .singleSeverityPunishment(true)
            .singleSeverityDurations(new OffenseLevelDurations(
                new DurationDetail(1, "days", "mute"), new DurationDetail(3, "days", "mute"), new DurationDetail(7, "days", "ban")))
            .build());
        PunishmentType untilNameChange = editor.updatePunishmentType(kit.server(), ACTOR, TARGETING, withLowFirst(before, unset).toBuilder()
            .singleSeverityPunishment(false)
            .permanentUntilUsernameChange(true)
            .build());

        assertThat(singleSeverity.isSingleSeverityPunishment()).isTrue();
        assertThat(untilNameChange.restrictsIdentity()).isTrue();
        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), ACTOR, TARGETING, before.toBuilder()
            .singleSeverityPunishment(true)
            .permanentUntilUsernameChange(false)
            .singleSeverityDurations(new OffenseLevelDurations(unset, unset, unset))
            .build()))
            .isInstanceOfSatisfying(ValidationException.class,
                invalid -> assertThat(invalid.getMachineCode()).isEqualTo(PunishmentTypeEditor.DURATION_INVALID));
    }

    @Test
    void aPartialUpdateOfACustomTypeKeepsEverythingItLeavesOut() {
        PunishmentType created = editor.createPunishmentType(kit.server(), ACTOR, configured("Griefing"));

        PunishmentType saved = editor.updatePunishmentType(kit.server(), ACTOR, created.getOrdinal(),
            PunishmentType.builder().playerDescription("Changed").build());

        assertThat(saved).isEqualTo(created.toBuilder().playerDescription("Changed").build());
        assertThat(kit.catalog().snapshot().find(created.getOrdinal())).contains(saved);
    }

    @Test
    void aPartialUpdateOfABuiltInTypeKeepsEverythingItLeavesOut() {
        PunishmentType before = kit.catalog().snapshot().find(MANUAL_BAN).orElseThrow();

        PunishmentType saved = editor.updatePunishmentType(kit.server(), ACTOR, MANUAL_BAN,
            PunishmentType.builder().staffDescription("Changed").build());

        assertThat(saved).isEqualTo(before.toBuilder().staffDescription("Changed").build());
    }

    @Test
    void coreTypesStoredBeforeTheSilentSettingStartAtTheirBuiltInDefaultUntilTheOwnerChoosesOtherwise() {
        kit.storeText(PunishmentTypeCatalog.TYPES_SETTINGS_TYPE, """
            [{"id":2,"ordinal":2,"name":"Manual Ban","category":"Administrative"},
             {"id":3,"ordinal":3,"name":"Security Ban","category":"Administrative"},
             {"id":4,"ordinal":4,"name":"Linked Ban","category":"Administrative"},
             {"id":30,"ordinal":30,"name":"Griefing","category":"Gameplay","customizable":true}]""");
        assertThat(silentTypes()).containsExactly("Security Ban", "Linked Ban");

        editor.updatePunishmentType(kit.server(), ACTOR, 4, PunishmentType.builder().silentByDefault(false).build());
        editor.updatePunishmentType(kit.server(), ACTOR, MANUAL_BAN, PunishmentType.builder().silentByDefault(true).build());
        editor.updatePunishmentType(kit.server(), ACTOR, 4, PunishmentType.builder().staffDescription("Changed").build());
        editor.updatePunishmentType(kit.server(), ACTOR, 3, PunishmentType.builder().staffDescription("Changed").build());

        assertThat(silentTypes()).containsExactly("Manual Ban", "Security Ban");
    }

    @Test
    void onlySecurityAndLinkedBansAreSilentOutOfTheBox() {
        editor.seedDefaultTypes(kit.server());

        assertThat(silentTypes()).containsExactly("Security Ban", "Linked Ban");
    }

    @Test
    void anEmptyDescriptionAndASwitchTurnedOffAreSaved() {
        PunishmentType created = editor.createPunishmentType(kit.server(), ACTOR, configured("Griefing"));

        PunishmentType saved = editor.updatePunishmentType(kit.server(), ACTOR, created.getOrdinal(),
            PunishmentType.builder().staffDescription("").canBeAltBlocking(false).build());

        assertThat(saved).isEqualTo(created.toBuilder().staffDescription("").canBeAltBlocking(false).build());
    }

    @Test
    void aPartialUpdateThatPutsStoredDurationsInEffectChecksTheirLength() {
        DurationDetail unset = new DurationDetail(0, "hours", "mute");
        PunishmentType created = editor.createPunishmentType(kit.server(), ACTOR, configured("Griefing").toBuilder()
            .singleSeverityDurations(new OffenseLevelDurations(unset, unset, unset))
            .build());

        assertThatThrownBy(() -> editor.updatePunishmentType(kit.server(), ACTOR, created.getOrdinal(),
            PunishmentType.builder().singleSeverityPunishment(true).build()))
            .isInstanceOfSatisfying(ValidationException.class,
                invalid -> assertThat(invalid.getMachineCode()).isEqualTo(PunishmentTypeEditor.DURATION_INVALID));
    }

    @Test
    void deletingTwiceReportsTheSecondAsMissing() {
        assertThat(editor.deletePunishmentType(kit.server(), ACTOR, CHAT_ABUSE)).isTrue();
        assertThat(editor.deletePunishmentType(kit.server(), ACTOR, CHAT_ABUSE)).isFalse();
    }

    @Test
    void switchingSingleSeverityOffBringsThePointsPerSeverityBack() {
        int ordinal = editor.createPunishmentType(kit.server(), ACTOR, configured("Griefing")).getOrdinal();

        PunishmentType single = update(ordinal, PunishmentType.builder().singleSeverityPunishment(true).singleSeverityPoints(9)
            .singleSeverityDurations(custom("Griefing").getDurations().low()));
        PunishmentType perSeverity = update(ordinal, PunishmentType.builder().singleSeverityPunishment(false));
        update(ordinal, PunishmentType.builder().singleSeverityPunishment(true));
        PunishmentType untilNameChange = update(ordinal,
            PunishmentType.builder().singleSeverityPunishment(false).permanentUntilUsernameChange(true));

        assertThat(pointsOf(single)).containsExactly(9, 9, 9);
        assertThat(pointsOf(perSeverity)).containsExactly(1, 2, 3);
        assertThat(perSeverity.getSingleSeverityPoints()).isEqualTo(9);
        assertThat(pointsOf(untilNameChange)).containsExactly(1, 2, 3);
    }

    @Test
    void everySeverityAndOffenseLevelNeedsALength() {
        DurationDetail day = new DurationDetail(1, "days", "ban");
        OffenseLevelDurations complete = new OffenseLevelDurations(day, day, day);
        OffenseLevelDurations withoutHabitual = new OffenseLevelDurations(day, day, null);
        int ordinal = editor.createPunishmentType(kit.server(), ACTOR, custom("Griefing")).getOrdinal();

        for (PunishmentDurations incomplete : Arrays.asList(
            new PunishmentDurations(null, null, null),
            new PunishmentDurations(complete, null, complete),
            new PunishmentDurations(complete, complete, withoutHabitual))) {
            assertDurationsRefused(() -> editor.createPunishmentType(kit.server(), ACTOR,
                custom("Scamming").toBuilder().durations(incomplete).build()));
            assertDurationsRefused(() -> update(ordinal, PunishmentType.builder().durations(incomplete)));
        }
        assertDurationsRefused(() -> editor.createPunishmentType(kit.server(), ACTOR,
            PunishmentType.builder().name("Scamming").category("Gameplay").build()));
    }

    @Test
    void aTypeNeedsOnlyTheLengthsItUses() {
        PunishmentType bare = PunishmentType.builder().category("Gameplay").build();
        DurationDetail day = new DurationDetail(1, "days", "ban");

        PunishmentType single = editor.createPunishmentType(kit.server(), ACTOR, bare.toBuilder().name("Griefing")
            .singleSeverityPunishment(true).singleSeverityDurations(new OffenseLevelDurations(day, day, day)).build());
        PunishmentType identity = editor.createPunishmentType(kit.server(), ACTOR,
            bare.toBuilder().name("Rude Name").permanentUntilUsernameChange(true).build());
        kit.store(PunishmentTypeCatalog.TYPES_SETTINGS_TYPE, List.of(
            PunishmentType.builder().id(6).ordinal(CHAT_ABUSE).name("Chat Abuse").category("Social").customizable(true).build()));
        PunishmentType builtIn = update(CHAT_ABUSE, PunishmentType.builder().staffDescription("Changed"));

        assertThat(single.isSingleSeverityPunishment()).isTrue();
        assertThat(identity.restrictsIdentity()).isTrue();
        assertThat(builtIn.getStaffDescription()).isEqualTo("Changed");
    }

    @Test
    void everyChangeIsAuditedOnceWithTheNameOfTheType() {
        int ordinal = editor.createPunishmentType(kit.server(), ACTOR, custom("Griefing")).getOrdinal();
        PunishmentType renamed = editor.updatePunishmentType(kit.server(), ACTOR, ordinal, custom("Vandalism"));
        editor.updatePunishmentType(kit.server(), ACTOR, ordinal, renamed);
        editor.deletePunishmentType(kit.server(), ACTOR, ordinal);
        editor.deletePunishmentType(kit.server(), ACTOR, ordinal);

        assertThat(audits.entries()).containsExactly(
            new CommittedAudits.Entry(ACTOR, "Created punishment type Griefing"),
            new CommittedAudits.Entry(ACTOR, "Changed punishment type Vandalism"),
            new CommittedAudits.Entry(ACTOR, "Deleted punishment type Vandalism"));
    }

    @Test
    void thePermissionsAreReadAgainOnlyWhenATypeWasAddedOrRemoved() {
        int ordinal = editor.createPunishmentType(kit.server(), ACTOR, custom("Griefing")).getOrdinal();
        verify(permissions, times(1)).evictPermissionCache();

        editor.updatePunishmentType(kit.server(), ACTOR, ordinal, custom("Vandalism"));
        verify(permissions, times(1)).evictPermissionCache();

        editor.deletePunishmentType(kit.server(), ACTOR, ordinal);
        verify(permissions, times(2)).evictPermissionCache();
    }

    private List<String> silentTypes() {
        return kit.catalog().snapshot().types().stream().filter(PunishmentType::silentByDefault).map(PunishmentType::getName).toList();
    }

    private PunishmentType update(int ordinal, PunishmentType.PunishmentTypeBuilder change) {
        return editor.updatePunishmentType(kit.server(), ACTOR, ordinal, change.build());
    }

    private static List<Integer> pointsOf(PunishmentType type) {
        return Stream.of("low", "regular", "severe").map(type::getPointsForSeverity).toList();
    }

    private static void assertDurationsRefused(ThrowingCallable change) {
        assertThatThrownBy(change).isInstanceOfSatisfying(ValidationException.class,
            invalid -> assertThat(invalid.getMachineCode()).isEqualTo(PunishmentTypeEditor.DURATION_INVALID));
    }

    private static PunishmentType custom(String name) {
        return withEveryLength(PunishmentType.builder().name(name).category("Gameplay").build());
    }

    private static PunishmentType configured(String name) {
        return withLowFirst(custom(name), new DurationDetail(1, "hours", "mute")).toBuilder()
            .staffDescription("For staff")
            .playerDescription("For players")
            .points(new PunishmentPoints(1, 2, 3))
            .customPoints(4)
            .canBeAltBlocking(true)
            .canBeStatWiping(true)
            .silentByDefault(true)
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
